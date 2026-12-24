package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.AttachLoanTermsRequest;
import com.familyfinance.dto.CreateLoanRequest;
import com.familyfinance.dto.DebtOverviewDTO;
import com.familyfinance.dto.InstallmentPrincipalRequest;
import com.familyfinance.dto.LoanDetailDTO;
import com.familyfinance.dto.LoanPaymentRequest;
import com.familyfinance.dto.LoanPaymentResultDTO;
import com.familyfinance.dto.PaymentSuggestionDTO;
import com.familyfinance.dto.PrepaymentRequest;
import com.familyfinance.dto.RateChangeRequest;
import com.familyfinance.dto.ReconcileRequest;
import com.familyfinance.dto.ReconcileResultDTO;
import com.familyfinance.service.LoanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/** Khoản vay có lịch trả và màn hình quản lý nợ (spec 004, contracts/api.md mục B). */
@RestController
@RequestMapping("/api/liabilities")
@RequiredArgsConstructor
public class LoanController {

    private final LoanService loanService;

    /** Tạo khoản vay mới (US1). */
    @PostMapping("/loans")
    public ApiResponse<LoanDetailDTO> create(@Valid @RequestBody CreateLoanRequest req) {
        return ApiResponse.success(loanService.createLoan(req));
    }

    /** Bổ sung điều khoản cho khoản nợ có sẵn (FR-004). */
    @PutMapping("/{id}/loan-terms")
    public ApiResponse<LoanDetailDTO> attachTerms(@PathVariable UUID id, @Valid @RequestBody AttachLoanTermsRequest req) {
        return ApiResponse.success(loanService.attachTerms(id, req));
    }

    /** Màn hình quản lý nợ (US3). */
    @GetMapping("/overview")
    public ApiResponse<DebtOverviewDTO> overview() {
        return ApiResponse.success(loanService.overview(LocalDate.now()));
    }

    /** Lịch trả đầy đủ (US1, FR-015). */
    @GetMapping("/{id}/schedule")
    public ApiResponse<LoanDetailDTO> schedule(@PathVariable UUID id) {
        return ApiResponse.success(loanService.schedule(id, LocalDate.now()));
    }

    /** Gợi ý trả kỳ chưa trả sớm nhất (US2, FR-009). date mặc định hôm nay. */
    @GetMapping("/{id}/payment-suggestion")
    public ApiResponse<PaymentSuggestionDTO> suggestion(
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.success(loanService.suggestion(id, date != null ? date : LocalDate.now()));
    }

    /** Trả một kỳ: giao dịch gốc + giao dịch lãi (US2). */
    @PostMapping("/{id}/loan-payment")
    public ApiResponse<LoanPaymentResultDTO> pay(@PathVariable UUID id, @Valid @RequestBody LoanPaymentRequest req) {
        return ApiResponse.success(loanService.pay(id, req));
    }

    /** Sửa khoản trả nợ vay (gốc và lãi của một kỳ). */
    @PostMapping("/{id}/loan-payment/update")
    public ApiResponse<LoanPaymentResultDTO> updatePayment(@PathVariable UUID id,
                                                           @Valid @RequestBody LoanPaymentRequest req) {
        return ApiResponse.success(loanService.updatePayment(id, req));
    }

    /** Trả trước gốc (FR-013). */
    @PostMapping("/{id}/prepayment")
    public ApiResponse<LoanPaymentResultDTO> prepay(@PathVariable UUID id, @Valid @RequestBody PrepaymentRequest req) {
        return ApiResponse.success(loanService.prepay(id, req));
    }

    /** Đổi lãi suất từ một ngày (FR-008). */
    @PostMapping("/{id}/rates")
    public ApiResponse<LoanDetailDTO> changeRate(@PathVariable UUID id, @Valid @RequestBody RateChangeRequest req) {
        return ApiResponse.success(loanService.changeRate(id, req));
    }

    /** Sửa gốc mỗi kỳ (FR-003). */
    @PostMapping("/{id}/installment-principal")
    public ApiResponse<LoanDetailDTO> changeInstallmentPrincipal(@PathVariable UUID id,
                                                                 @Valid @RequestBody InstallmentPrincipalRequest req) {
        return ApiResponse.success(loanService.changeInstallmentPrincipal(id, req));
    }

    /** Đối chiếu dư nợ ngân hàng (FR-016). */
    @PostMapping("/{id}/reconcile")
    public ApiResponse<ReconcileResultDTO> reconcile(@PathVariable UUID id, @Valid @RequestBody ReconcileRequest req) {
        return ApiResponse.success(loanService.reconcile(id, req));
    }
}
