package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Account;
import com.familyfinance.domain.entity.SavingsDetail;
import com.familyfinance.domain.enumtype.AccountType;
import com.familyfinance.dto.AccountCreateRequest;
import com.familyfinance.dto.AccountLedgerPageDTO;
import com.familyfinance.dto.AccountOverviewDTO;
import com.familyfinance.dto.AccountResponse;
import com.familyfinance.dto.AccountUpdateRequest;
import com.familyfinance.dto.SavingsDetailRequest;
import com.familyfinance.dto.SavingsInfoDTO;
import com.familyfinance.mapper.AccountMapper;
import com.familyfinance.mapper.SavingsMapper;
import com.familyfinance.repository.AccountRepo;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.repository.SavingsDetailRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.savings.SavingsCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Tài khoản (007, spec US1 / US2 / US5). Số dư luôn tính từ sổ cái; cột cache accounts.balance chỉ
 * stored procedure ghi. Tạo tài khoản đi qua sp_create_account (bút toán OPENING cho số dư ban đầu);
 * đóng / mở lại / sửa là cập nhật siêu dữ liệu với khóa lạc quan (@Version).
 */
@Service
@RequiredArgsConstructor
public class AccountService {

    /** Thứ tự và nhãn nhóm trên trang Tài khoản. */
    private static final Map<AccountType, String> GROUP_LABELS = new LinkedHashMap<>();

    static {
        GROUP_LABELS.put(AccountType.CASH, "Chi tiêu");
        GROUP_LABELS.put(AccountType.BANK, "Ngân hàng");
        GROUP_LABELS.put(AccountType.SALARY, "Lương");
        GROUP_LABELS.put(AccountType.SAVINGS, "Tiết kiệm");
        GROUP_LABELS.put(AccountType.FUND, "Quỹ");
        GROUP_LABELS.put(AccountType.ADVANCE, "Tạm ứng");
    }

    private static final LocalDate MIN_DATE = LocalDate.of(1900, 1, 1);
    private static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

    private final AccountRepo accountRepo;
    private final AccountMapper accountMapper;
    private final SavingsMapper savingsMapper;
    private final LiabilityRepo liabilityRepo;
    private final SavingsDetailRepo savingsDetailRepo;
    private final FamilyContext familyContext;
    private final Clock clock;

    /* ======================= Danh sách ======================= */

    /** GET /api/accounts: tài khoản của gia đình hiện tại; mặc định ẩn tài khoản đã đóng (research R7). */
    @Transactional(readOnly = true)
    public List<AccountResponse> listAll() {
        return listAll(false);
    }

    /** Tài khoản của gia đình hiện tại kèm số dư từ sổ cái. */
    @Transactional(readOnly = true)
    public List<AccountResponse> listAll(boolean includeClosed) {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<Account> accounts = includeClosed
                ? accountRepo.findAllByFamilyId(familyId)
                : accountRepo.findAllByFamilyIdAndClosedAtIsNull(familyId);
        return withLedgerBalance(familyId, accounts);
    }

    /** Mọi tài khoản của một gia đình kèm số dư từ sổ cái. */
    public List<AccountResponse> listByFamily(UUID familyId) {
        return withLedgerBalance(familyId, accountRepo.findAllByFamilyId(familyId));
    }

    /* ======================= Tạo / sửa ======================= */

    /**
     * POST /api/accounts. Gửi lại cùng requestId: id suy ra giống nhau nên sp_create_account bỏ qua.
     * Số dư ban đầu ghi bút toán OPENING, không tính thu / chi (FR-013).
     */
    @Transactional
    public AccountResponse create(AccountCreateRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        String requestId = blankToNull(req.getRequestId());
        UUID id = requestId != null
                ? UUID.nameUUIDFromBytes(("account:" + familyId + ":" + requestId).getBytes(StandardCharsets.UTF_8))
                : UUID.randomUUID();
        LocalDate openingDate = req.getOpeningDate() != null ? req.getOpeningDate() : LocalDate.now(clock);
        accountRepo.createAccount(id, familyId, req.getName().trim(), req.getType().name(), blankToNull(req.getNote()),
                req.getOpeningBalance() != null ? req.getOpeningBalance() : 0L, openingDate,
                familyContext.getCurrentUserId(), requestId != null ? "account-opening:" + requestId : null);
        return toResponse(familyId, require(familyId, id));
    }

    /** Sửa tài khoản sau khi kiểm tra phiên bản và tên trùng. */
    @Transactional
    public AccountResponse update(UUID id, AccountUpdateRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Account a = require(familyId, id);
        checkVersion(a, req.getVersion());
        String name = req.getName().trim();
        if (a.getClosedAt() == null && accountRepo.openNameTaken(familyId, name, a.getId())) {
            throw new BusinessException("ACCOUNT_NAME_DUPLICATE", "Đã có tài khoản tên \"" + name + "\"");
        }
        a.setName(name);
        a.setNote(blankToNull(req.getNote()));
        if (req.getType() != null && req.getType() != a.getType()) {
            a.setType(req.getType());   // tg_accounts_type_guard từ chối nếu đã có giao dịch
        }
        return toResponse(familyId, saveChecked(a));
    }

    /* ======================= Đóng / mở lại / xóa ======================= */

    /** Đóng khi số dư 0, không còn quỹ mở, không khoản cố định nào dùng (FR-015). */
    @Transactional
    public AccountResponse close(UUID id, Integer version) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Account a = require(familyId, id);
        checkVersion(a, version);
        if (a.getClosedAt() != null) {
            return toResponse(familyId, a);
        }
        assertClosable(a);
        a.setClosedAt(OffsetDateTime.now(clock));
        return toResponse(familyId, saveChecked(a));
    }

    /** Dùng chung cho đóng tài khoản và tất toán sổ tiết kiệm (SavingsService). */
    void assertClosable(Account a) {
        long balance = accountRepo.ledgerBalance(a.getId());
        if (balance != 0) {
            throw new BusinessException("ACCOUNT_BALANCE_NOT_ZERO",
                    "Tài khoản còn số dư " + balance + "; hãy chuyển tiền sang tài khoản khác trước",
                    Map.of("balance", balance));
        }
        assertNoOpenFundsOrUse(a);
    }

    /** Không cho đóng khi còn quỹ mở hoặc khoản định kỳ đang dùng tài khoản. */
    void assertNoOpenFundsOrUse(Account a) {
        List<String> funds = accountRepo.openFundNames(a.getId());
        if (!funds.isEmpty()) {
            throw new BusinessException("ACCOUNT_HAS_OPEN_FUNDS",
                    "Tài khoản còn quỹ đang mở: " + String.join(", ", funds), Map.of("funds", funds));
        }
        List<String> recurring = accountRepo.activeRecurringNames(a.getId());
        if (!recurring.isEmpty()) {
            throw new BusinessException("ACCOUNT_IN_USE",
                    "Tài khoản đang được khoản cố định dùng: " + String.join(", ", recurring),
                    Map.of("recurringItems", recurring));
        }
    }

    /** Đóng không kiểm tra lại (SavingsService đã kiểm tra và vừa chuyển hết số dư trong cùng transaction). */
    @Transactional
    void markClosed(Account a) {
        a.setClosedAt(OffsetDateTime.now(clock));
        saveChecked(a);
    }

    /** Mở lại tài khoản đã đóng, nếu tên chưa bị tài khoản khác dùng. */
    @Transactional
    public AccountResponse reopen(UUID id, Integer version) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Account a = require(familyId, id);
        checkVersion(a, version);
        if (a.getClosedAt() == null) {
            return toResponse(familyId, a);
        }
        if (accountRepo.openNameTaken(familyId, a.getName(), a.getId())) {
            throw new BusinessException("ACCOUNT_NAME_DUPLICATE",
                    "Đã có tài khoản đang mở tên \"" + a.getName() + "\"; đổi tên tài khoản kia trước");
        }
        a.setClosedAt(null);
        return toResponse(familyId, saveChecked(a));
    }

    /** Chỉ xóa hẳn tài khoản chưa từng có giao dịch, quỹ hay khoản cố định (FR-016). */
    @Transactional
    public void delete(UUID id, Integer version) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Account a = require(familyId, id);
        checkVersion(a, version);
        if (accountRepo.hasLedgerLines(id) || accountRepo.hasAnyFund(id) || accountRepo.isReferenced(id)) {
            throw new BusinessException("ACCOUNT_HAS_HISTORY",
                    "Tài khoản đã có giao dịch, quỹ hoặc khoản cố định; chỉ đóng được, không xóa được");
        }
        savingsDetailRepo.findById(id).ifPresent(savingsDetailRepo::delete);
        accountRepo.delete(a);
    }

    /* ======================= Tổng quan ======================= */

    /** GET /api/accounts/overview (FR-010, FR-011). */
    @Transactional(readOnly = true)
    public AccountOverviewDTO overview(YearMonth month, boolean includeClosed) {
        UUID familyId = familyContext.getCurrentFamilyId();
        YearMonth m = month != null ? month : YearMonth.now(clock);
        LocalDate today = LocalDate.now(clock);

        List<Account> accounts = includeClosed
                ? accountRepo.findAllByFamilyId(familyId)
                : accountRepo.findAllByFamilyIdAndClosedAtIsNull(familyId);
        Map<UUID, Long> balances = ledgerBalances(accounts);
        Map<UUID, Long> fundCounts = fundCounts(familyId);
        Map<UUID, long[]> flows = new HashMap<>();
        for (Object[] r : accountRepo.monthFlows(familyId, m.toString())) {
            flows.put((UUID) r[0], new long[]{num(r[1]), num(r[2])});
        }
        Map<UUID, SavingsDetail> savings = savingsDetailRepo.findByFamilyId(familyId).stream()
                .collect(Collectors.toMap(SavingsDetail::getAccountId, Function.identity()));

        AccountOverviewDTO dto = new AccountOverviewDTO();
        dto.setMonth(m.toString());
        Map<AccountType, AccountOverviewDTO.Group> groups = new LinkedHashMap<>();
        GROUP_LABELS.forEach((type, label) -> {
            AccountOverviewDTO.Group g = new AccountOverviewDTO.Group();
            g.setType(type.name());
            g.setLabel(label);
            groups.put(type, g);
        });

        long assets = 0;
        long advance = 0;
        for (Account a : accounts.stream().sorted(Comparator.comparing(Account::getName,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))).toList()) {
            long bal = balances.getOrDefault(a.getId(), 0L);
            AccountOverviewDTO.Item item = accountMapper.toOverviewItem(a);
            item.setBalance(bal);
            item.setFundCount(fundCounts.getOrDefault(a.getId(), 0L));
            long[] f = flows.getOrDefault(a.getId(), new long[]{0, 0});
            item.setMonthIn(f[0]);
            item.setMonthOut(f[1]);
            if (a.getType() == AccountType.SAVINGS) {
                item.setSavings(savingsInfo(savings.get(a.getId()), bal, today));
            }
            AccountOverviewDTO.Group g = groups.computeIfAbsent(a.getType(), t -> {
                AccountOverviewDTO.Group ng = new AccountOverviewDTO.Group();
                ng.setType(t.name());
                ng.setLabel(t.name());
                return ng;
            });
            g.getAccounts().add(item);
            g.setTotal(g.getTotal() + bal);
            if (a.getClosedAt() == null) {
                if (a.getType() == AccountType.ADVANCE && bal < 0) {
                    advance += bal;
                } else if (bal > 0) {
                    assets += bal;
                }
            }
        }
        long debt = liabilityRepo.totalRemaining(familyId);
        dto.setTotalAssets(assets);
        dto.setTotalAdvance(advance);
        dto.setTotalDebt(debt);
        dto.setNetWorth(assets + advance - debt);
        dto.setGroups(groups.values().stream().filter(g -> !g.getAccounts().isEmpty()).toList());
        return dto;
    }

    /* ======================= Lịch sử ======================= */

    /** GET /api/accounts/{id}/ledger (FR-017). */
    @Transactional(readOnly = true)
    public AccountLedgerPageDTO ledger(UUID id, LocalDate from, LocalDate to, int page, int size) {
        return ledger(id, null, from, to, page, size);
    }

    /**
     * month (YYYY-MM): lọc theo tháng hạch toán, khớp số dư đầu / cuối tháng của sổ cái và cột "Tháng này"
     * trên danh sách; from / to: lọc theo ngày giao dịch.
     */
    @Transactional(readOnly = true)
    public AccountLedgerPageDTO ledger(UUID id, String month, LocalDate from, LocalDate to, int page, int size) {
        UUID familyId = familyContext.getCurrentFamilyId();
        require(familyId, id);
        int s = size <= 0 ? 50 : Math.min(size, 200);
        int p = Math.max(page, 0);
        LocalDate f = from != null ? from : MIN_DATE;
        LocalDate t = to != null ? to : MAX_DATE;

        AccountLedgerPageDTO dto = new AccountLedgerPageDTO();
        dto.setAccountId(id);
        dto.setBalance(accountRepo.ledgerBalance(id));
        dto.setFrom(from);
        dto.setTo(to);
        dto.setPage(p);
        dto.setSize(s);
        String m = month == null ? "" : month.trim();
        Object[] totals = accountRepo.ledgerTotals(id, m, f, t).get(0);
        dto.setTotalItems(num(totals[0]));
        dto.setTotalIn(num(totals[1]));
        dto.setTotalOut(num(totals[2]));

        List<AccountLedgerPageDTO.Line> lines = new ArrayList<>();
        for (Object[] r : accountRepo.ledgerPage(id, m, f, t, s, p * s)) {
            AccountLedgerPageDTO.Line l = new AccountLedgerPageDTO.Line();
            l.setEntryId((UUID) r[1]);
            l.setTransactionId((UUID) r[2]);
            l.setDate(toLocalDate(r[3]));
            l.setKind((String) r[4]);
            l.setType((String) r[5]);
            l.setNote((String) r[6]);
            l.setFundId((UUID) r[7]);
            l.setFundName((String) r[8]);
            long amount = num(r[9]);
            l.setInAmount(Math.max(amount, 0));
            l.setOutAmount(Math.max(-amount, 0));
            l.setBalanceAfter(num(r[10]));
            l.setCounterAccountName((String) r[11]);
            if (Boolean.TRUE.equals(r[24]) && r[2] != null) {
                AccountLedgerPageDTO.TxRef tx = new AccountLedgerPageDTO.TxRef();
                tx.setId((UUID) r[2]);
                tx.setVersion(r[12] == null ? null : ((Number) r[12]).intValue());
                tx.setType((String) r[14]);
                tx.setAmount(num(r[15]));
                tx.setDate(toLocalDate(r[16]));
                tx.setClosingMonth((String) r[17]);
                tx.setAccountFrom((UUID) r[18]);
                tx.setAccountTo((UUID) r[19]);
                tx.setFundId((UUID) r[20]);
                tx.setLiabilityId((UUID) r[21]);
                tx.setOwnerType((String) r[22]);
                tx.setNote((String) r[23]);
                tx.setLocked(Boolean.TRUE.equals(r[25]));
                tx.setDebtPayment(r[21] != null || Boolean.TRUE.equals(r[26]));
                l.setTransaction(tx);
            }
            lines.add(l);
        }
        dto.setItems(lines);
        return dto;
    }

    /* ======================= Sổ tiết kiệm ======================= */

    /** PUT /api/accounts/{id}/savings: tạo hoặc cập nhật thông tin sổ (FR-019). */
    @Transactional
    public SavingsInfoDTO saveSavings(UUID id, SavingsDetailRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Account a = require(familyId, id);
        if (a.getType() != AccountType.SAVINGS) {
            throw new BusinessException("ACCOUNT_NOT_SAVINGS", "Chỉ tài khoản tiết kiệm có thông tin sổ");
        }
        SavingsDetail d = savingsDetailRepo.findById(id).orElse(null);
        if (d == null) {
            d = new SavingsDetail();
            d.setAccountId(id);
            d.setFamilyId(familyId);
        } else if (req.getVersion() == null || !Objects.equals(req.getVersion(), d.getVersion())) {
            throw new BusinessException("ACCOUNT_VERSION_CONFLICT",
                    "Thông tin sổ đã thay đổi bởi người khác; hãy tải lại");
        }
        d.setDepositNo(blankToNull(req.getDepositNo()));
        d.setBank(blankToNull(req.getBank()));
        d.setDepositDate(req.getDepositDate());
        d.setTermMonths(req.getTermMonths());
        d.setAnnualRate(req.getAnnualRate());
        d.setUpdatedAt(OffsetDateTime.now(clock));
        try {
            d = savingsDetailRepo.saveAndFlush(d);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new BusinessException("ACCOUNT_VERSION_CONFLICT",
                    "Thông tin sổ đã thay đổi bởi người khác; hãy tải lại");
        }
        return savingsInfo(d, accountRepo.ledgerBalance(id), LocalDate.now(clock));
    }

    /** Thông tin sổ + giá trị suy ra; null khi chưa nhập gì. */
    SavingsInfoDTO savingsInfo(SavingsDetail d, long balance, LocalDate today) {
        if (d == null) {
            return null;
        }
        SavingsCalculator.Result r = SavingsCalculator.compute(balance, d.getDepositDate(), d.getTermMonths(),
                d.getAnnualRate(), today);
        SavingsInfoDTO dto = savingsMapper.toInfo(d);
        dto.setMaturityDate(r.maturityDate());
        dto.setExpectedInterest(r.expectedInterest());
        dto.setMaturityStatus(r.status().name());
        dto.setDaysToMaturity(r.daysToMaturity());
        return dto;
    }

    /* ======================= Tiện ích ======================= */

    /** Tài khoản thuộc gia đình; không có thì báo ACCOUNT_NOT_FOUND. */
    Account require(UUID familyId, UUID id) {
        return accountRepo.findByIdAndFamilyId(id, familyId)
                .orElseThrow(() -> new BusinessException("ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản"));
    }

    /** Tài khoản kèm số dư sổ cái và số quỹ đang mở. */
    AccountResponse toResponse(UUID familyId, Account a) {
        return response(a, accountRepo.ledgerBalance(a.getId()), fundCounts(familyId).getOrDefault(a.getId(), 0L));
    }

    /** Số dư (sổ cái) và số quỹ mở là giá trị tính ra; các trường còn lại do AccountMapper map. */
    private AccountResponse response(Account a, long balance, long fundCount) {
        AccountResponse r = accountMapper.toResponse(a);
        r.setBalance(balance);
        r.setFundCount(fundCount);
        return r;
    }

    /** Gắn số dư sổ cái và số quỹ cho cả danh sách bằng một lần truy vấn mỗi loại. */
    private List<AccountResponse> withLedgerBalance(UUID familyId, List<Account> accounts) {
        Map<UUID, Long> ledger = ledgerBalances(accounts);
        Map<UUID, Long> funds = fundCounts(familyId);
        return accounts.stream().map(a -> {
            return response(a, ledger.getOrDefault(a.getId(), 0L), funds.getOrDefault(a.getId(), 0L));
        }).toList();
    }

    /** Bảng tra số dư sổ cái theo mã tài khoản. */
    private Map<UUID, Long> ledgerBalances(List<Account> accounts) {
        Map<UUID, Long> ledger = new HashMap<>();
        if (!accounts.isEmpty()) {
            for (Object[] row : accountRepo.ledgerBalances(accounts.stream().map(Account::getId).toList())) {
                ledger.put((UUID) row[0], num(row[1]));
            }
        }
        return ledger;
    }

    /** Bảng tra số quỹ đang mở theo mã tài khoản. */
    private Map<UUID, Long> fundCounts(UUID familyId) {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] r : accountRepo.openFundCounts(familyId)) {
            counts.put((UUID) r[0], num(r[1]));
        }
        return counts;
    }

    /** So phiên bản người dùng đang sửa với phiên bản hiện tại. */
    private void checkVersion(Account a, Integer version) {
        if (version == null || !Objects.equals(version, a.getVersion())) {
            throw new BusinessException("ACCOUNT_VERSION_CONFLICT",
                    "Tài khoản đã thay đổi bởi người khác; hãy tải lại");
        }
    }

    /** Lưu và đổi lỗi khóa lạc quan thành lỗi nghiệp vụ. */
    private Account saveChecked(Account a) {
        try {
            return accountRepo.saveAndFlush(a);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new BusinessException("ACCOUNT_VERSION_CONFLICT",
                    "Tài khoản đã thay đổi bởi người khác; hãy tải lại");
        }
    }

    /** Đọc số từ kết quả truy vấn, null tính là 0. */
    private static long num(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }

    /** Đổi giá trị ngày từ truy vấn native sang LocalDate. */
    private static LocalDate toLocalDate(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof LocalDate d) {
            return d;
        }
        if (o instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        return LocalDate.parse(o.toString());
    }

    /** Chuỗi trống thành null. */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
