package com.familyfinance.service.recurring;

import com.familyfinance.domain.enumtype.DecisionStatus;
import com.familyfinance.domain.enumtype.SuggestionStatus;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Tính gợi ý cố định (spec 005 FR-009..FR-012, FR-019; data-model 5a). Lớp thuần: không Spring, không DB.
 * Gợi ý đang chờ không lưu; mỗi lần đọc suy ra từ mục, quyết định và giao dịch liên kết.
 */
public final class SuggestionPlanner {

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private SuggestionPlanner() {
    }

    /** Ngày gợi ý của tháng: ngày cấu hình, hoặc ngày cuối tháng nếu tháng ngắn hơn. */
    public static LocalDate suggestedDate(YearMonth month, int suggestionDay) {
        return month.atDay(Math.min(Math.max(1, suggestionDay), month.lengthOfMonth()));
    }

    /**
     * Các tháng có gợi ý (bất kể đã xử lý hay chưa): mục hoạt động, chưa lưu trữ,
     * first_suggestion_month ≤ m ≤ tháng của hôm nay, đã tới ngày gợi ý, và có số tiền.
     */
    public static List<YearMonth> eligibleMonths(PlannerItem item, LocalDate today) {
        List<YearMonth> months = new ArrayList<>();
        if (!item.active() || item.archived() || item.firstSuggestionMonth() == null) {
            return months;
        }
        YearMonth current = YearMonth.from(today);
        for (YearMonth m = item.firstSuggestionMonth(); !m.isAfter(current); m = m.plusMonths(1)) {
            if (suggestedDate(m, item.suggestionDay()).isAfter(today)) {
                continue;
            }
            if (RecurringAmountCalculator.amountFor(item.pattern(), m).isPresent()) {
                months.add(m);
            }
        }
        return months;
    }

    /**
     * Bảng 5a theo thứ tự ưu tiên.
     *
     * @param activeItemMonthTx      có giao dịch ACTIVE với recurring_item_id = mục và closing_month = tháng
     * @param decision               quyết định đã lưu (null nếu không có)
     * @param decisionTxEffective    giao dịch của quyết định ACCEPTED còn hiệu lực (theo chuỗi điều chỉnh)
     */
    public static SuggestionStatus status(boolean activeItemMonthTx, DecisionStatus decision, boolean decisionTxEffective) {
        if (activeItemMonthTx) {
            return SuggestionStatus.ACCEPTED;
        }
        if (decision == DecisionStatus.ACCEPTED && decisionTxEffective) {
            return SuggestionStatus.ACCEPTED;
        }
        if (decision == DecisionStatus.SKIPPED) {
            return SuggestionStatus.SKIPPED;
        }
        return SuggestionStatus.PENDING;
    }

    /**
     * Giao dịch hiệu lực bắt đầu từ {@code txId}: chính nó nếu còn ACTIVE, ngược lại giao dịch ACTIVE
     * ở cuối chuỗi adjusts_transaction_id (giao dịch thay thế khi điều chỉnh tháng đã khóa).
     */
    public static Optional<UUID> effectiveTransaction(UUID txId, Map<UUID, TxLink> links) {
        if (txId == null) {
            return Optional.empty();
        }
        Map<UUID, List<UUID>> replacements = new HashMap<>();
        for (TxLink l : links.values()) {
            if (l.adjustsTransactionId() != null) {
                replacements.computeIfAbsent(l.adjustsTransactionId(), k -> new ArrayList<>()).add(l.id());
            }
        }
        Set<UUID> seen = new HashSet<>();
        List<UUID> queue = new ArrayList<>(List.of(txId));
        while (!queue.isEmpty()) {
            UUID id = queue.remove(0);
            if (!seen.add(id)) {
                continue;
            }
            TxLink l = links.get(id);
            if (l != null && l.active()) {
                return Optional.of(id);
            }
            queue.addAll(replacements.getOrDefault(id, List.of()));
        }
        return Optional.empty();
    }
}
