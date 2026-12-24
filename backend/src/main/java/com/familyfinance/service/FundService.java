package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Account;
import com.familyfinance.domain.entity.Fund;
import com.familyfinance.domain.entity.FundMovement;
import com.familyfinance.domain.enumtype.AccountType;
import com.familyfinance.dto.FundHistoryDTO;
import com.familyfinance.dto.FundMovementRequest;
import com.familyfinance.dto.FundMovementResultDTO;
import com.familyfinance.dto.FundOverviewDTO;
import com.familyfinance.dto.FundResponse;
import com.familyfinance.dto.FundUpsertRequest;
import com.familyfinance.mapper.FundMapper;
import com.familyfinance.repository.AccountRepo;
import com.familyfinance.repository.FundMovementRepo;
import com.familyfinance.repository.FundRepo;
import com.familyfinance.security.FamilyContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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

/**
 * Quỹ (007, spec US4). Số dư quỹ = bút toán gắn quỹ + phân bổ (fn_fund_balance); phần chưa phân bổ =
 * số dư tài khoản chứa − Σ số dư quỹ. Phân bổ / chuyển giữa các quỹ ghi CHỈ qua
 * fundMovementRepo.record / reverseBatch trong lớp này (SingleWritePathTest).
 */
@Service
@RequiredArgsConstructor
public class FundService {

    private final FundRepo fundRepo;
    private final FundMovementRepo fundMovementRepo;
    private final AccountRepo accountRepo;
    private final FundMapper fundMapper;
    private final FamilyContext familyContext;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    /* ======================= Đọc ======================= */

    /** GET /api/funds: quỹ của gia đình hiện tại (mặc định ẩn quỹ đã đóng), kèm số dư thực. */
    @Transactional(readOnly = true)
    public List<FundResponse> list(boolean includeClosed) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Map<UUID, Long> balances = balances(familyId);
        List<Fund> funds = includeClosed ? fundRepo.findByFamilyId(familyId)
                : fundRepo.findByFamilyIdAndClosedAtIsNull(familyId);
        return funds.stream().map(f -> {
            FundResponse r = fundMapper.toResponse(f);
            r.setBalance(balances.getOrDefault(f.getId(), 0L));
            return r;
        }).toList();
    }

    /** GET /api/funds/overview (FR-030…FR-032). */
    @Transactional(readOnly = true)
    public FundOverviewDTO overview(boolean includeClosed) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Map<UUID, Long> balances = balances(familyId);
        Map<UUID, Long> spent = new HashMap<>();
        for (Object[] r : fundRepo.monthSpent(familyId, YearMonth.now(clock).toString())) {
            spent.put((UUID) r[0], num(r[1]));
        }
        List<Fund> all = fundRepo.findByFamilyId(familyId);
        Map<UUID, Account> accounts = new LinkedHashMap<>();
        for (Account a : accountRepo.findAllByFamilyId(familyId)) {
            boolean hasFund = all.stream().anyMatch(f -> a.getId().equals(f.getAccountId()));
            boolean openFundAccount = a.getType() == AccountType.FUND && a.getClosedAt() == null;
            if (hasFund || openFundAccount) {
                accounts.put(a.getId(), a);
            }
        }

        FundOverviewDTO dto = new FundOverviewDTO();
        List<Account> ordered = accounts.values().stream()
                .sorted(Comparator.comparing((Account a) -> a.getType() != AccountType.FUND)
                        .thenComparing(Account::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        for (Account a : ordered) {
            FundOverviewDTO.AccountGroup g = new FundOverviewDTO.AccountGroup();
            g.setAccountId(a.getId());
            g.setAccountName(a.getName());
            g.setAccountType(a.getType().name());
            long accBalance = accountRepo.ledgerBalance(a.getId());
            long allocated = 0;
            for (Fund f : all) {
                if (!a.getId().equals(f.getAccountId())) {
                    continue;
                }
                long bal = balances.getOrDefault(f.getId(), 0L);
                allocated += bal;
                if (!includeClosed && f.getClosedAt() != null) {
                    continue;
                }
                g.getFunds().add(item(f, bal, spent.getOrDefault(f.getId(), 0L)));
            }
            g.getFunds().sort(Comparator.comparing(FundOverviewDTO.Item::getName, String.CASE_INSENSITIVE_ORDER));
            g.setAccountBalance(accBalance);
            g.setAllocated(allocated);
            g.setUnallocated(accBalance - allocated);
            dto.getAccounts().add(g);
        }
        return dto;
    }

    /* ======================= Tạo / sửa / trạng thái ======================= */

    /** Tạo quỹ trong tài khoản đang mở, tên không trùng trong cùng tài khoản. */
    @Transactional
    public FundResponse create(FundUpsertRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        if (req.getAccountId() == null) {
            throw new BusinessException("VALIDATION_ERROR", "accountId: Chọn tài khoản chứa quỹ");
        }
        Account account = accountRepo.findByIdAndFamilyId(req.getAccountId(), familyId)
                .orElseThrow(() -> new BusinessException("ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản chứa"));
        if (account.getClosedAt() != null) {
            throw new BusinessException("ACCOUNT_CLOSED", "Tài khoản \"" + account.getName() + "\" đã đóng");
        }
        String name = req.getName().trim();
        if (fundRepo.openNameTaken(account.getId(), name, new UUID(0, 0))) {
            throw new BusinessException("FUND_NAME_DUPLICATE", "Đã có quỹ tên \"" + name + "\" trong tài khoản này");
        }
        Fund f = new Fund();
        f.setFamilyId(familyId);
        f.setAccountId(account.getId());
        f.setName(name);
        f.setType(req.getType());
        f.setLocked(false);
        f.setTargetAmount(req.getTargetAmount());
        f.setNote(blankToNull(req.getNote()));
        return response(saveChecked(f));
    }

    /** Sửa quỹ sau khi kiểm tra phiên bản và tên trùng. */
    @Transactional
    public FundResponse update(UUID id, FundUpsertRequest req) {
        Fund f = require(id);
        checkVersion(f, req.getVersion());
        String name = req.getName().trim();
        if (f.getClosedAt() == null && fundRepo.openNameTaken(f.getAccountId(), name, f.getId())) {
            throw new BusinessException("FUND_NAME_DUPLICATE", "Đã có quỹ tên \"" + name + "\" trong tài khoản này");
        }
        f.setName(name);
        f.setType(req.getType());
        f.setTargetAmount(req.getTargetAmount());
        f.setNote(blankToNull(req.getNote()));
        return response(saveChecked(f));
    }

    /** Khóa hoặc mở khóa quỹ. */
    @Transactional
    public FundResponse setLocked(UUID id, Integer version, boolean locked) {
        Fund f = require(id);
        checkVersion(f, version);
        f.setLocked(locked);
        return response(saveChecked(f));
    }

    /** Đóng quỹ có số dư 0 và không khoản cố định nào dùng (FR-037). */
    @Transactional
    public FundResponse close(UUID id, Integer version) {
        Fund f = require(id);
        checkVersion(f, version);
        if (f.getClosedAt() != null) {
            return response(f);
        }
        long balance = fundRepo.balance(id);
        if (balance != 0) {
            throw new BusinessException("FUND_BALANCE_NOT_ZERO",
                    "Quỹ còn số dư " + balance + "; hãy chuyển sang quỹ khác trước", Map.of("balance", balance));
        }
        List<String> recurring = fundRepo.activeRecurringNames(id);
        if (!recurring.isEmpty()) {
            throw new BusinessException("FUND_IN_USE",
                    "Quỹ đang được khoản cố định dùng: " + String.join(", ", recurring),
                    Map.of("recurringItems", recurring));
        }
        f.setClosedAt(OffsetDateTime.now(clock));
        return response(saveChecked(f));
    }

    /** Mở lại quỹ đã đóng. */
    @Transactional
    public FundResponse reopen(UUID id, Integer version) {
        Fund f = require(id);
        checkVersion(f, version);
        if (f.getClosedAt() == null) {
            return response(f);
        }
        if (fundRepo.openNameTaken(f.getAccountId(), f.getName(), f.getId())) {
            throw new BusinessException("FUND_NAME_DUPLICATE",
                    "Đã có quỹ đang mở tên \"" + f.getName() + "\"; đổi tên quỹ kia trước");
        }
        Account account = accountRepo.findById(f.getAccountId()).orElseThrow();
        if (account.getClosedAt() != null) {
            throw new BusinessException("ACCOUNT_CLOSED", "Tài khoản chứa \"" + account.getName() + "\" đã đóng");
        }
        f.setClosedAt(null);
        return response(saveChecked(f));
    }

    /* ======================= Phân bổ ======================= */

    /** POST /api/funds/movements: một hoặc nhiều dòng trong một lô (FR-034, FR-034a). */
    @Transactional
    public FundMovementResultDTO move(FundMovementRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        String requestId = blankToNull(req.getRequestId());
        String idem = requestId != null ? "fund-move:" + requestId : null;
        UUID batchId = requestId != null
                ? UUID.nameUUIDFromBytes(("fund-batch:" + familyId + ":" + requestId).getBytes(StandardCharsets.UTF_8))
                : UUID.randomUUID();
        List<Map<String, Object>> lines = new ArrayList<>();
        for (FundMovementRequest.Line l : req.getLines()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("from", l.getFromFundId());
            m.put("to", l.getToFundId());
            m.put("amount", l.getAmount());
            lines.add(m);
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(lines);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        LocalDate date = req.getDate() != null ? req.getDate() : LocalDate.now(clock);
        fundMovementRepo.record(familyId, req.getAccountId(), batchId, json, date, blankToNull(req.getNote()),
                familyContext.getCurrentUserId(), idem);
        if (idem != null) {
            batchId = fundMovementRepo.findFirstByFamilyIdAndIdempotencyKey(familyId, idem + ":1")
                    .map(FundMovement::getBatchId).orElse(batchId);
        }
        return result(batchId, req.getAccountId());
    }

    /** DELETE /api/funds/movements/{batchId}: ghi lô đảo (chỉ khi tháng của lô còn mở). */
    @Transactional
    public FundMovementResultDTO reverseBatch(UUID batchId) {
        UUID familyId = familyContext.getCurrentFamilyId();
        UUID newBatch = UUID.randomUUID();
        fundMovementRepo.reverseBatch(familyId, batchId, newBatch, familyContext.getCurrentUserId(), null);
        UUID accountId = fundMovementRepo.findFirstByBatchId(batchId).map(FundMovement::getAccountId).orElse(null);
        return result(newBatch, accountId);
    }

    /** GET /api/funds/{id}/history (FR-036). month null / rỗng = mọi tháng. */
    @Transactional(readOnly = true)
    public FundHistoryDTO history(UUID id, String month, int page, int size) {
        Fund f = require(id);
        int s = size <= 0 ? 50 : Math.min(size, 200);
        int p = Math.max(page, 0);
        String m = month == null ? "" : month.trim();
        FundHistoryDTO dto = new FundHistoryDTO();
        dto.setFundId(f.getId());
        dto.setBalance(fundRepo.balance(f.getId()));
        dto.setPage(p);
        dto.setSize(s);
        dto.setTotalItems(fundMovementRepo.historyCount(f.getId(), m));
        for (Object[] r : fundMovementRepo.history(f.getId(), m, s, p * s)) {
            FundHistoryDTO.Line l = new FundHistoryDTO.Line();
            l.setDate(r[0] instanceof java.sql.Date d ? d.toLocalDate() : (LocalDate) r[0]);
            l.setSource((String) r[1]);
            l.setKind((String) r[2]);
            l.setNote((String) r[3]);
            long amount = num(r[4]);
            l.setInAmount(Math.max(amount, 0));
            l.setOutAmount(Math.max(-amount, 0));
            l.setBalanceAfter(num(r[5]));
            l.setTransactionId((UUID) r[6]);
            l.setBatchId((UUID) r[7]);
            l.setCounterFundName((String) r[8]);
            l.setReversible(Boolean.TRUE.equals(r[9]));
            dto.getItems().add(l);
        }
        return dto;
    }

    /* ======================= Tiện ích ======================= */

    /** Kết quả phân bổ: mã lô và tình trạng mới của tài khoản chứa. */
    private FundMovementResultDTO result(UUID batchId, UUID accountId) {
        FundMovementResultDTO r = new FundMovementResultDTO();
        r.setBatchId(batchId);
        r.setAccount(overview(false).getAccounts().stream()
                .filter(g -> Objects.equals(g.getAccountId(), accountId)).findFirst().orElse(null));
        return r;
    }

    /** Quỹ kèm số dư, số đã chi trong tháng và tiến độ so với mục tiêu. */
    private FundOverviewDTO.Item item(Fund f, long balance, long monthSpent) {
        FundOverviewDTO.Item i = fundMapper.toOverviewItem(f);
        i.setBalance(balance);
        i.setMonthSpent(monthSpent);
        if (f.getTargetAmount() != null && f.getTargetAmount() > 0) {
            i.setProgressPct(Math.max(0, (double) balance / f.getTargetAmount()));
        }
        return i;
    }

    /** Quỹ kèm số dư hiện tại. */
    private FundResponse response(Fund f) {
        FundResponse r = fundMapper.toResponse(f);
        r.setBalance(f.getId() != null ? fundRepo.balance(f.getId()) : 0L);
        return r;
    }

    /** Bảng tra số dư theo mã quỹ. */
    private Map<UUID, Long> balances(UUID familyId) {
        Map<UUID, Long> m = new HashMap<>();
        for (Object[] r : fundRepo.balances(familyId)) {
            m.put((UUID) r[0], num(r[1]));
        }
        return m;
    }

    /** Quỹ thuộc gia đình; không có thì báo FUND_NOT_FOUND. */
    private Fund require(UUID id) {
        return fundRepo.findByIdAndFamilyId(id, familyContext.getCurrentFamilyId())
                .orElseThrow(() -> new BusinessException("FUND_NOT_FOUND", "Không tìm thấy quỹ"));
    }

    /** So phiên bản người dùng đang sửa với phiên bản hiện tại. */
    private void checkVersion(Fund f, Integer version) {
        if (version == null || !Objects.equals(version, f.getVersion())) {
            throw new BusinessException("FUND_VERSION_CONFLICT", "Quỹ đã thay đổi bởi người khác; hãy tải lại");
        }
    }

    /** Lưu và đổi lỗi khóa lạc quan thành lỗi nghiệp vụ. */
    private Fund saveChecked(Fund f) {
        try {
            return fundRepo.saveAndFlush(f);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new BusinessException("FUND_VERSION_CONFLICT", "Quỹ đã thay đổi bởi người khác; hãy tải lại");
        }
    }

    /** Đọc số từ kết quả truy vấn, null tính là 0. */
    private static long num(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }

    /** Chuỗi trống thành null. */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
