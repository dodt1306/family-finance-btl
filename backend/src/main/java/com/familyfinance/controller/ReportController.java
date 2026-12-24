package com.familyfinance.controller;

import com.familyfinance.dto.AccountBalanceDTO;
import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.ExpenseBreakdownItem;
import com.familyfinance.dto.LiabilityProgressDTO;
import com.familyfinance.dto.SpendableByMonthDTO;
import com.familyfinance.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** API số liệu báo cáo theo gia đình. */
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    /** Số tiền có thể chi theo từng tháng trong khoảng. */
    @GetMapping("/spendable-by-month")
    public ApiResponse<List<SpendableByMonthDTO>> spendableByMonth(
            @RequestParam UUID familyId,
            @RequestParam String from,
            @RequestParam String to
    ) {
        return ApiResponse.success(reportService.getSpendableByMonth(familyId, from, to));
    }

    /** Cơ cấu chi tiêu trong tháng. */
    @GetMapping("/expense-breakdown")
    public ApiResponse<List<ExpenseBreakdownItem>> expenseBreakdown(
            @RequestParam UUID familyId,
            @RequestParam String month
    ) {
        return ApiResponse.success(reportService.expenseBreakdown(familyId, month));
    }

    /** Số dư các tài khoản. */
    @GetMapping("/balance")
    public ApiResponse<List<AccountBalanceDTO>> balances(@RequestParam UUID familyId) {
        return ApiResponse.success(reportService.balances(familyId));
    }

    /** Số nợ còn lại theo từng tháng. */
    @GetMapping("/liability-progress")
    public ApiResponse<List<LiabilityProgressDTO>> liabilityProgress(
            @RequestParam UUID liabilityId,
            @RequestParam String from,
            @RequestParam String to
    ) {
        return ApiResponse.success(reportService.liabilityProgress(liabilityId, from, to));
    }
}

