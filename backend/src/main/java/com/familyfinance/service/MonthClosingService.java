package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.MonthlyClosing;
import com.familyfinance.domain.enumtype.ClosingStatus;
import com.familyfinance.domain.enumtype.PeriodStatus;
import com.familyfinance.dto.ClosingDTO;
import com.familyfinance.dto.ClosingPreviewDTO;
import com.familyfinance.dto.MonthSummaryDTO;
import com.familyfinance.dto.ReopenResultDTO;
import com.familyfinance.mapper.MonthlyClosingMapper;
import com.familyfinance.repository.AccountingPeriodRepo;
import com.familyfinance.repository.MonthlyClosingBalanceRepo;
import com.familyfinance.repository.MonthlyClosingRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Chốt số dư hằng tháng (US3): xem trước (chỉ đọc), chốt (ảnh chụp bất biến + khóa kỳ),
 * mở lại tháng chốt muộn nhất, xem bản chốt. Ghi chỉ qua sp_close_month / sp_reopen_month.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class MonthClosingService {

    private final MonthlyClosingRepo closingRepo;
    private final MonthlyClosingBalanceRepo balanceRepo;
    private final AccountingPeriodRepo periodRepo;
    private final MonthSummaryService summaryService;
    private final MonthlyClosingMapper mapper;
    private final FamilyContext familyContext;

    /** Không ghi gì, kể cả không tạo hàng accounting_periods (research R7). */
    @Transactional(readOnly = true)
    public ClosingPreviewDTO preview(String month) {
        UUID familyId = familyContext.getCurrentFamilyId();
        MonthSummaryDTO s = summaryService.summary(familyId, month);

        ClosingPreviewDTO dto = new ClosingPreviewDTO();
        dto.setMonth(month);
        dto.setPeriodStatus(s.periodStatus());
        String blocker = closingRepo.closeBlocker(familyId, month);
        dto.setCanClose(blocker == null);
        dto.setBlockingReason(blocker);
        dto.setLatestClosedMonth(periodRepo.latestClosedMonth(familyId));
        dto.setCarryIn(s.carryIn());
        dto.setTotalIncome(s.income());
        dto.setTotalExpense(s.expense());
        dto.setTotalAllocation(s.allocation());
        dto.setTotalWithdrawal(s.withdrawal());
        dto.setAdjustmentNet(s.adjustmentNet());
        dto.setResult(s.spendable());
        dto.setAccounts(mapper.toAccountDtos(closingRepo.monthAccountBalances(familyId, month)));
        return dto;
    }

    /** familyId truyền từ query (giữ tương thích, tùy chọn) phải khớp gia đình đăng nhập. */
    public ClosingDTO close(UUID requestedFamilyId, String month) {
        UUID familyId = summaryService.requireCurrentFamily(requestedFamilyId);
        summaryService.requireValidMonth(month);
        closingRepo.closeMonth(familyId, month, familyContext.getCurrentUserId());
        return closing(familyId, month);
    }

    /** Mở lại tháng đã chốt; bản chốt cũ chuyển sang SUPERSEDED. */
    public ReopenResultDTO reopen(String month, String reason) {
        UUID familyId = familyContext.getCurrentFamilyId();
        summaryService.requireValidMonth(month);
        // Lý do rỗng: sp_reopen_month báo REASON_REQUIRED (controller đã chặn trước bằng @Valid).
        closingRepo.reopenMonth(familyId, month, familyContext.getCurrentUserId(), reason == null ? null : reason.trim());

        List<MonthlyClosing> superseded = closingRepo
                .findByFamilyIdAndMonthAndStatusOrderBySupersededAtDesc(familyId, month, ClosingStatus.SUPERSEDED);
        UUID supersededId = superseded.isEmpty() ? null : superseded.get(0).getId();
        return new ReopenResultDTO(month, PeriodStatus.OPEN.name(), supersededId);
    }

    /** Bản chốt đang hiệu lực của tháng. */
    @Transactional(readOnly = true)
    public ClosingDTO getClosing(String month) {
        UUID familyId = familyContext.getCurrentFamilyId();
        summaryService.requireValidMonth(month);
        return closing(familyId, month);
    }

    /** Dựng bản chốt kèm số dư tài khoản và lịch sử chốt. */
    private ClosingDTO closing(UUID familyId, String month) {
        MonthlyClosing active = closingRepo.findByFamilyIdAndMonthAndStatus(familyId, month, ClosingStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException("CLOSING_NOT_FOUND", "Tháng " + month + " chưa được chốt"));

        ClosingDTO dto = mapper.toClosingDto(active);
        dto.setPeriodStatus(summaryService.periodStatus(familyId, month));
        dto.setCanClose(false);
        dto.setBlockingReason("MONTH_ALREADY_CLOSED");
        dto.setLatestClosedMonth(periodRepo.latestClosedMonth(familyId));
        dto.setAccounts(mapper.toAccountDtos(balanceRepo.findRowsByClosingId(active.getId())));
        dto.setHistory(mapper.toHistoryItems(closingRepo
                .findByFamilyIdAndMonthAndStatusOrderBySupersededAtDesc(familyId, month, ClosingStatus.SUPERSEDED)));
        return dto;
    }
}
