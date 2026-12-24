package com.familyfinance.service.advance;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Account;
import com.familyfinance.domain.enumtype.AccountType;
import com.familyfinance.dto.advance.AdvanceItemDTO;
import com.familyfinance.dto.advance.AdvanceItemsDTO;
import com.familyfinance.dto.advance.ItemRepaymentsDTO;
import com.familyfinance.dto.advance.MonthRepaymentsDTO;
import com.familyfinance.mapper.AdvanceMapper;
import com.familyfinance.repository.AccountRepo;
import com.familyfinance.repository.AdvanceAllocationRepo;
import com.familyfinance.repository.AdvanceAllocationRepo.InflowRow;
import com.familyfinance.repository.AdvanceAllocationRepo.ItemRow;
import com.familyfinance.repository.AdvanceAllocationRepo.SelectedRow;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Allocation;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Inflow;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Item;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.ItemKey;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Result;
import com.familyfinance.service.advance.AdvanceAllocationCalculator.Selected;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 011: đọc trạng thái hoàn trả tạm ứng (contracts/api.md §B.1, §B.2, §B.4). Ghi nằm ở
 * TransactionService.recordAdvanceRepay (cửa ghi duy nhất); lớp này chỉ đọc và tính.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdvanceService {

    public static final String FILTER_OPEN = "OPEN";
    public static final String FILTER_PAID = "PAID";
    public static final String FILTER_ALL = "ALL";

    private static final Pattern MONTH = Pattern.compile("^[0-9]{4}-(0[1-9]|1[0-2])$");

    private final AdvanceAllocationRepo advanceAllocationRepo;
    private final AccountRepo accountRepo;
    private final UserRepo userRepo;
    private final AdvanceMapper advanceMapper;
    private final FamilyContext familyContext;

    /** Ảnh chụp một tài khoản tạm ứng: dữ liệu đọc từ DB + kết quả phép tính. */
    public record AdvanceState(Account account, long balance, List<ItemRow> items, List<InflowRow> inflows,
                               Result result) {

        public Map<ItemKey, ItemRow> itemsByKey() {
            Map<ItemKey, ItemRow> m = new LinkedHashMap<>();
            for (ItemRow r : items) {
                m.put(key(r), r);
            }
            return m;
        }

        public Map<UUID, InflowRow> inflowsById() {
            Map<UUID, InflowRow> m = new LinkedHashMap<>();
            for (InflowRow r : inflows) {
                m.put(r.getSourceId(), r);
            }
            return m;
        }
    }

    /** Khóa nhận diện khoản ứng: loại + mã. */
    static ItemKey key(ItemRow r) {
        return new ItemKey(r.getItemType(), r.getItemId());
    }

    /* ======================= Trạng thái ======================= */

    /** Tài khoản tạm ứng của gia đình hiện tại, kèm trạng thái đầy đủ. */
    public AdvanceState state(UUID accountId) {
        return compute(requireAdvanceAccount(familyContext.getCurrentFamilyId(), accountId), null);
    }

    /**
     * Trạng thái dùng cho bước kiểm tra khi ghi hoàn trả (research R3): bỏ tiền vào {@code excludeInflowId}
     * (giao dịch hoàn trả vừa ghi trong cùng transaction) và phân bổ chọn của nó.
     */
    public AdvanceState stateForUpdate(UUID familyId, UUID accountId, UUID excludeInflowId) {
        return compute(requireAdvanceAccount(familyId, accountId), excludeInflowId);
    }

    /** Tài khoản phải thuộc gia đình và là loại ADVANCE. */
    public Account requireAdvanceAccount(UUID familyId, UUID accountId) {
        return accountRepo.findByIdAndFamilyId(accountId, familyId)
                .filter(a -> a.getType() == AccountType.ADVANCE)
                .orElseThrow(() -> new BusinessException("ADVANCE_ACCOUNT_NOT_FOUND", "Không tìm thấy tài khoản tạm ứng"));
    }

    /** Tính tình trạng tạm ứng, có thể bỏ qua một lần hoàn trả. */
    private AdvanceState compute(Account account, UUID excludeInflowId) {
        UUID accountId = account.getId();
        List<ItemRow> itemRows = advanceAllocationRepo.items(accountId);
        List<InflowRow> inflowRows = advanceAllocationRepo.inflows(accountId).stream()
                .filter(r -> !r.getSourceId().equals(excludeInflowId))
                .toList();
        List<SelectedRow> selectedRows = advanceAllocationRepo.effectiveSelected(accountId);

        List<Item> items = itemRows.stream()
                .map(r -> new Item(key(r), LocalDate.parse(r.getDate()), null, r.getAmount()))
                .toList();
        List<Inflow> inflows = inflowRows.stream()
                .map(r -> new Inflow(r.getSourceId(), LocalDate.parse(r.getDate()), null, r.getAmount()))
                .toList();
        List<Selected> selected = new ArrayList<>();
        for (SelectedRow s : selectedRows) {
            if (s.getRepayTransactionId().equals(excludeInflowId)) {
                continue;
            }
            ItemKey k;
            if (s.getItemTransactionId() != null) {
                // Khoản bị điều chỉnh thay thế: phân bổ đi theo giao dịch thay thế; hủy hẳn thì bỏ (research R4).
                if (s.getMappedItemTx() == null) {
                    continue;
                }
                k = new ItemKey("TRANSACTION", s.getMappedItemTx());
            } else {
                k = new ItemKey("OPENING", s.getItemEntryId());
            }
            selected.add(new Selected(s.getRepayTransactionId(), k, s.getAmount()));
        }

        Result result = AdvanceAllocationCalculator.compute(items, inflows, selected);

        long balance = accountRepo.ledgerBalance(accountId);
        if (excludeInflowId == null) {
            long identity = inflows.stream().mapToLong(Inflow::amount).sum() - items.stream().mapToLong(Item::amount).sum();
            if (identity != balance) {
                log.warn("011: tài khoản tạm ứng {} lệch đẳng thức nền: tiền vào − khoản = {}, số dư sổ cái = {}",
                        accountId, identity, balance);
            }
        }
        return new AdvanceState(account, balance, itemRows, inflowRows, result);
    }

    /* ======================= §B.1 Danh sách khoản ======================= */

    /** Các khoản ứng theo bộ lọc. */
    public AdvanceItemsDTO items(UUID accountId, String filter) {
        return toItemsDTO(state(accountId), filter);
    }

    /** Lọc OPEN / PAID / ALL và tính tổng hợp. */
    public AdvanceItemsDTO toItemsDTO(AdvanceState st, String filter) {
        String f = filter == null || filter.isBlank() ? FILTER_OPEN : filter.trim().toUpperCase();
        if (!Set.of(FILTER_OPEN, FILTER_PAID, FILTER_ALL).contains(f)) {
            throw new BusinessException("BAD_REQUEST", "filter phải là OPEN, PAID hoặc ALL");
        }
        Result r = st.result();
        List<AdvanceItemDTO> list = new ArrayList<>();
        for (ItemRow row : st.items()) {
            var s = r.items().get(key(row));
            boolean keep = switch (f) {
                case FILTER_OPEN -> !AdvanceAllocationCalculator.PAID.equals(s.status());
                case FILTER_PAID -> AdvanceAllocationCalculator.PAID.equals(s.status());
                default -> true;
            };
            if (keep) {
                list.add(advanceMapper.toItem(row, s, describe(row)));
            }
        }
        AdvanceItemsDTO dto = new AdvanceItemsDTO();
        dto.setAccount(new AdvanceItemsDTO.AccountRef(st.account().getId(), st.account().getName(), st.balance()));
        dto.setSummary(new AdvanceItemsDTO.Summary(r.totalAdvanced(), r.totalRepaid(), r.totalRemaining(), r.unallocated()));
        dto.setItems(list);
        return dto;
    }

    /** Tên hiển thị của khoản ứng. */
    static String describe(ItemRow row) {
        if (row.getNote() != null && !row.getNote().isBlank()) {
            return row.getNote().trim();
        }
        return switch (Objects.toString(row.getTxType(), "")) {
            case "EXPENSE" -> "Khoản chi";
            case "TRANSFER" -> "Chuyển tiền";
            case "OPENING" -> "Số dư ban đầu";
            default -> "Khoản tạm ứng";
        };
    }

    /* ======================= §B.2 Các lần hoàn của một khoản ======================= */

    /** Các lần hoàn trả của một khoản ứng. */
    public ItemRepaymentsDTO itemRepayments(UUID accountId, String itemType, UUID itemId) {
        AdvanceState st = state(accountId);
        ItemKey k = new ItemKey(itemType == null ? null : itemType.toUpperCase(), itemId);
        ItemRow row = st.itemsByKey().get(k);
        if (row == null) {
            throw new BusinessException("ADVANCE_ITEM_NOT_FOUND", "Khoản tạm ứng không còn tồn tại");
        }
        Map<UUID, InflowRow> inflows = st.inflowsById();
        List<Allocation> mine = st.result().allocations().stream().filter(a -> a.item().equals(k)).toList();

        UUID familyId = st.account().getFamilyId();
        Set<UUID> fromIds = mine.stream().map(a -> inflows.get(a.inflowId())).filter(Objects::nonNull)
                .map(InflowRow::getAccountFrom).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, String> accountNames = new HashMap<>();
        for (Account a : accountRepo.findAllById(fromIds)) {
            if (familyId.equals(a.getFamilyId())) {
                accountNames.put(a.getId(), a.getName());
            }
        }
        Set<UUID> actorIds = mine.stream().map(a -> inflows.get(a.inflowId())).filter(Objects::nonNull)
                .map(InflowRow::getCreatedBy).filter(Objects::nonNull).collect(Collectors.toSet());
        var actors = userRepo.displayRefsInFamily(familyId, actorIds);

        List<ItemRepaymentsDTO.Repayment> out = new ArrayList<>();
        for (Allocation a : mine) {
            InflowRow in = inflows.get(a.inflowId());
            if (in == null) {
                continue;
            }
            ItemRepaymentsDTO.AccountName from = in.getAccountFrom() == null ? null
                    : new ItemRepaymentsDTO.AccountName(in.getAccountFrom(), accountNames.get(in.getAccountFrom()));
            var ref = in.getCreatedBy() == null ? null : actors.get(in.getCreatedBy());
            ItemRepaymentsDTO.Actor actor = ref == null ? null : new ItemRepaymentsDTO.Actor(ref.getId(),
                    ref.getDisplayName() != null ? ref.getDisplayName() : ref.getUsername(),
                    !Boolean.TRUE.equals(ref.getCurrentMember()));
            out.add(new ItemRepaymentsDTO.Repayment("TRANSACTION".equals(in.getSourceType()) ? in.getSourceId() : null,
                    LocalDate.parse(in.getDate()), a.amount(), a.kind(), from, actor));
        }
        out.sort(Comparator.comparing(ItemRepaymentsDTO.Repayment::getDate));
        return new ItemRepaymentsDTO(advanceMapper.toItem(row, st.result().items().get(k), describe(row)), out);
    }

    /* ======================= §B.4 Phân bổ của các lần hoàn trong tháng ======================= */

    /** Phân bổ của các lần hoàn trả trong tháng. */
    public MonthRepaymentsDTO monthRepayments(String month) {
        if (month == null || !MONTH.matcher(month).matches()) {
            throw new BusinessException("MONTH_INVALID", "Tháng không hợp lệ: " + month);
        }
        UUID familyId = familyContext.getCurrentFamilyId();
        Map<UUID, MonthRepaymentsDTO.TxAllocations> byTx = new LinkedHashMap<>();
        for (UUID accountId : advanceAccountsWithInflowInMonth(familyId, month)) {
            AdvanceState st = compute(requireAdvanceAccount(familyId, accountId), null);
            Map<ItemKey, ItemRow> items = st.itemsByKey();
            Map<UUID, List<Allocation>> grouped = AdvanceAllocationCalculator.byInflow(st.result());
            for (InflowRow in : st.inflows()) {
                if (!"TRANSACTION".equals(in.getSourceType()) || !month.equals(in.getClosingMonth())) {
                    continue;
                }
                List<MonthRepaymentsDTO.Allocation> list = new ArrayList<>();
                long used = 0;
                for (Allocation a : grouped.getOrDefault(in.getSourceId(), List.of())) {
                    ItemRow row = items.get(a.item());
                    if (row == null) {
                        continue;
                    }
                    used += a.amount();
                    list.add(new MonthRepaymentsDTO.Allocation(row.getItemType(), row.getItemId(),
                            LocalDate.parse(row.getDate()), describe(row), a.amount(), a.kind()));
                }
                byTx.put(in.getSourceId(), new MonthRepaymentsDTO.TxAllocations(accountId, list, in.getAmount() - used));
            }
        }
        return new MonthRepaymentsDTO(month, byTx);
    }

    /** Tài khoản tạm ứng có tiền vào trong tháng. */
    private List<UUID> advanceAccountsWithInflowInMonth(UUID familyId, String month) {
        return advanceAllocationRepo.advanceAccountsWithInflowInMonth(familyId, month);
    }
}
