package com.familyfinance.service;

import com.familyfinance.common.MonthUtil;
import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.dto.AccountBalanceDTO;
import com.familyfinance.dto.ExpenseBreakdownItem;
import com.familyfinance.dto.LiabilityProgressDTO;
import com.familyfinance.dto.MonthSummaryDTO;
import com.familyfinance.dto.SpendableByMonthDTO;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.repository.TransactionRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/** Số liệu cho các báo cáo theo tháng. */
@Service
@RequiredArgsConstructor
public class ReportService {

    private final TransactionRepo transactionRepo;
    private final MonthSummaryService monthSummaryService;
    private final LiabilityRepo liabilityRepo;
    private final LiabilityService liabilityService;
    private final AccountService accountService;

    /** Số tiền có thể chi của từng tháng trong khoảng. */
    public List<SpendableByMonthDTO> getSpendableByMonth(
            UUID requestedFamilyId, String from, String to) {

        UUID familyId = monthSummaryService.requireCurrentFamily(requestedFamilyId);
        List<SpendableByMonthDTO> result = new ArrayList<>();

        for (String month : MonthUtil.range(from, to)) {
            MonthSummaryDTO s = monthSummaryService.summary(familyId, month);
            // transfer = phân bổ; carryOver = phần chuyển từ tháng trước (có dấu)
            result.add(new SpendableByMonthDTO(
                    month, s.income(), s.expense(), s.allocation(), s.carryIn(), s.spendable()
            ));
        }

        return result;
    }

    /**
     * 010 FR-042: số dư tài khoản theo sổ cái. familyId của client phải khớp gia đình đăng nhập
     * (trước đây endpoint đọc được số dư của gia đình khác).
     */
    public List<AccountBalanceDTO> balances(UUID requestedFamilyId) {
        UUID familyId = monthSummaryService.requireCurrentFamily(requestedFamilyId);
        return accountService.listByFamily(familyId).stream()
                // balance = số dư theo sổ cái (FR-008), không đọc cache
                .map(a -> new AccountBalanceDTO(a.getId(), a.getName(), a.getType(), a.getBalance()))
                .toList();
    }

    /** Cơ cấu chi tiêu của tháng; không tính chuyển khoản nội bộ và phân bổ quỹ. */
    public List<ExpenseBreakdownItem> expenseBreakdown(UUID requestedFamilyId, String month) {

        UUID familyId = monthSummaryService.requireCurrentFamily(requestedFamilyId);
        List<Transaction> txs =
                transactionRepo.findActiveByFamilyAndMonth(familyId, month);

        Map<String, Long> map = new HashMap<>();

        for (Transaction tx : txs) {
            // Chỉ tiền ra khỏi gia đình (FR-009/FR-011): chuyển khoản nội bộ và phân bổ quỹ không phải chi.
            if (tx.getType() == TransactionType.EXPENSE) {

                String category =
                        tx.getFundId() != null ? "FUND" : "LIVING";

                map.put(category,
                        map.getOrDefault(category, 0L) + tx.getAmount());
            }
        }

        return map.entrySet().stream()
                .map(e -> new ExpenseBreakdownItem(e.getKey(), e.getValue()))
                .toList();
    }
    /** Số nợ còn lại cuối mỗi tháng trong khoảng. */
    public List<LiabilityProgressDTO> liabilityProgress(
            UUID liabilityId, String from, String to) {

        // Khoản nợ phải thuộc gia đình đăng nhập; số còn lại là số cuối từng tháng (003 FR-011, FR-012).
        liabilityService.requireOwnLiability(liabilityId);
        monthSummaryService.requireValidMonth(from);
        monthSummaryService.requireValidMonth(to);

        List<LiabilityProgressDTO> result = new ArrayList<>();
        for (Object[] row : liabilityRepo.progress(liabilityId, from, to)) {
            result.add(new LiabilityProgressDTO(
                    (String) row[0], ((Number) row[1]).longValue(), ((Number) row[2]).longValue()));
        }
        return result;
    }
}

