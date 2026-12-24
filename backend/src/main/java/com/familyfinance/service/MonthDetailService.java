package com.familyfinance.service;

import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.dto.MonthDetailResponse;
import com.familyfinance.dto.MonthFlowDTO;
import com.familyfinance.repository.AnalyticsRepo;
import com.familyfinance.dto.MonthSummaryDTO;
import com.familyfinance.repository.LiabilityMovementRepo;
import com.familyfinance.repository.LoanPaymentRepo;
import com.familyfinance.repository.TransactionRepo;
import com.familyfinance.repository.UserRepo;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/** Dựng dữ liệu trang Chi tiết tháng. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MonthDetailService {

    private final TransactionRepo transactionRepo;
    private final UserRepo userRepo;
    private final LiabilityMovementRepo liabilityMovementRepo;
    private final LoanPaymentRepo loanPaymentRepo;
    private final MonthSummaryService monthSummaryService;
    private final AnalyticsRepo analyticsRepo;

    /** Chi tiết tháng, không gồm giao dịch đã hủy. */
    public MonthDetailResponse getDetail(UUID requestedFamilyId, String month) {
        return getDetail(requestedFamilyId, month, false);
    }

    /**
     * includeVoided = true: danh sách giao dịch gồm cả giao dịch đã hủy (status VOIDED) để xem lại
     * lịch sử (FR-005). Mặc định false: chỉ giao dịch hiện hành, như trước. Summary không đổi.
     */
    public MonthDetailResponse getDetail(UUID requestedFamilyId, String month, boolean includeVoided) {

        UUID familyId = monthSummaryService.requireCurrentFamily(requestedFamilyId);

        /* ================= SUMMARY (fn_month_summary) ================= */

        MonthSummaryDTO s = monthSummaryService.summary(familyId, month);

        // Mua trả sau phát sinh trong tháng: chỉ hiển thị, chi được tính khi trả nợ (quyết định 002).
        List<Object[]> credit = liabilityMovementRepo.creditPurchases(familyId, month);
        Object[] c = credit.isEmpty() ? new Object[]{0L, 0L} : credit.get(0);
        long creditPurchases = ((Number) c[0]).longValue();
        long creditPurchaseCount = ((Number) c[1]).longValue();

        // "Trong đó lãi vay" (004 FR-010a).
        Long li = loanPaymentRepo.interestOfMonth(familyId, month);
        long loanInterest = li == null ? 0 : li;

        MonthDetailResponse.Summary summary =
                new MonthDetailResponse.Summary(
                        s.income(),
                        s.expense(),
                        s.allocation(),   // trường "transfer" giữ tên cũ, nay = phân bổ
                        s.carryIn(),      // có dấu: dương = dư tháng trước
                        s.spendable(),
                        s.allocation(),
                        s.withdrawal(),
                        s.adjustmentNet(),
                        s.periodStatus(),
                        creditPurchases,
                        creditPurchaseCount,
                        loanInterest,
                        monthFlow(familyId, month)
                );

        /* ================= TRANSACTIONS (mặc định chỉ ACTIVE) ================= */

        List<Transaction> txs = includeVoided
                ? transactionRepo.findByFamilyIdAndClosingMonth(familyId, month)
                : transactionRepo.findActiveByFamilyAndMonth(familyId, month);
        List<MonthDetailResponse.TransactionItem> rawItems = new ArrayList<>();

        // Tên người hủy cho giao dịch VOIDED (FR-005, US1/AC3); chỉ tra khi có giao dịch đã hủy.
        Map<UUID, String> voiders = userRepo.usernamesInFamily(familyId, txs.stream()
                .map(Transaction::getVoidedBy).filter(Objects::nonNull).collect(Collectors.toSet()));

        for (Transaction tx : txs) {
            rawItems.add(
                    new MonthDetailResponse.TransactionItem(
                            tx.getId(),
                            tx.getDate().toString(),
                            tx.getType().name(),
                            tx.getSource().name(),
                            tx.getAmount(),
                            nameOf(tx),
                            tx.getAccountFrom(),
                            tx.getAccountTo(),
                            tx.getFundId(),
                            tx.getLiabilityId(),
                            tx.getVersion(),
                            tx.getStatus() != null ? tx.getStatus().name() : null,
                            tx.getVoidedAt() != null ? tx.getVoidedAt().toString() : null,
                            tx.getVoidedBy() != null ? voiders.get(tx.getVoidedBy()) : null
                    )
            );
        }

        /* ================= WARNINGS ================= */

        List<MonthDetailResponse.Warning> warnings = new ArrayList<>();

        if (s.spendable() < 0) {
            warnings.add(new MonthDetailResponse.Warning(
                    "MONTH_NEGATIVE",
                    "Tháng này chi vượt thu nhập"
            ));
        } else if (s.spendable() < s.income() * 0.2) {
            warnings.add(new MonthDetailResponse.Warning(
                    "LOW_SPENDABLE",
                    "Tiền tiêu được thấp"
            ));
        }

        return new MonthDetailResponse(
                month,
                s.periodStatus(),
                summary,
                rawItems,
                warnings
        );
    }

    /* ================= HELPERS ================= */

    /** Dòng tiền của tháng theo fn_month_flow (008, research R4) — tiêu đề trang Chi tiết tháng đọc từ đây. */
    private MonthFlowDTO monthFlow(UUID familyId, String month) {
        List<Object[]> rows = analyticsRepo.monthFlow(familyId, month, month);
        return rows.isEmpty() ? new MonthFlowDTO() : MonthFlowDTO.fromRow(rows.get(0));
    }

    /** Tên hiển thị của giao dịch: ghi chú, không có thì dùng loại. */
    private String nameOf(Transaction tx) {
        if (StringUtils.isNotBlank(tx.getNote())) {
            return tx.getNote();
        }
        return tx.getType().name();
    }
}
