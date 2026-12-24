package com.familyfinance.controller;

import com.familyfinance.dto.AccountCreateRequest;
import com.familyfinance.dto.AccountLedgerPageDTO;
import com.familyfinance.dto.AccountOverviewDTO;
import com.familyfinance.dto.AccountResponse;
import com.familyfinance.dto.AccountUpdateRequest;
import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.SavingsDetailRequest;
import com.familyfinance.dto.SavingsInfoDTO;
import com.familyfinance.dto.SettleSavingsRequest;
import com.familyfinance.dto.SettleSavingsResultDTO;
import com.familyfinance.dto.VersionRequest;
import com.familyfinance.service.AccountService;
import com.familyfinance.service.SavingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** API quản lý tài khoản tiền và sổ tiết kiệm. */
@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;
    private final SavingsService savingsService;

    /** Body cũ {name, type} vẫn hợp lệ; 007 thêm note, openingBalance, openingDate, requestId (tùy chọn). */
    @PostMapping
    public ApiResponse<AccountResponse> create(@Valid @RequestBody AccountCreateRequest request) {
        return ApiResponse.success(accountService.create(request));
    }

    /**
     * balance = số dư tính từ sổ cái (cùng tên trường JSON như trước). 007: chỉ tài khoản của gia đình
     * hiện tại; mặc định ẩn tài khoản đã đóng. familyId cũ được chấp nhận và bỏ qua.
     */
    @GetMapping
    public ApiResponse<List<AccountResponse>> list(@RequestParam(defaultValue = "false") boolean includeClosed) {
        return ApiResponse.success(accountService.listAll(includeClosed));
    }

    /** Tổng quan tài khoản theo nhóm, kèm tiền vào / ra trong tháng. */
    @GetMapping("/overview")
    public ApiResponse<AccountOverviewDTO> overview(@RequestParam(required = false) String month,
                                                    @RequestParam(defaultValue = "false") boolean includeClosed) {
        YearMonth m = month == null || month.isBlank() ? null : YearMonth.parse(month);
        return ApiResponse.success(accountService.overview(m, includeClosed));
    }

    /** Sửa tên, loại, ghi chú của tài khoản. */
    @PutMapping("/{id}")
    public ApiResponse<AccountResponse> update(@PathVariable UUID id, @Valid @RequestBody AccountUpdateRequest request) {
        return ApiResponse.success(accountService.update(id, request));
    }

    /** Đóng tài khoản không còn dùng. */
    @PostMapping("/{id}/close")
    public ApiResponse<AccountResponse> close(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return ApiResponse.success(accountService.close(id, request.getVersion()));
    }

    /** Mở lại tài khoản đã đóng. */
    @PostMapping("/{id}/reopen")
    public ApiResponse<AccountResponse> reopen(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return ApiResponse.success(accountService.reopen(id, request.getVersion()));
    }

    /** Xóa tài khoản chưa từng phát sinh. */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable UUID id, @RequestParam Integer version) {
        accountService.delete(id, version);
        return ApiResponse.success();
    }

    /** Lịch sử sổ cái của tài khoản, có lọc và phân trang. */
    @GetMapping("/{id}/ledger")
    public ApiResponse<AccountLedgerPageDTO> ledger(
            @PathVariable UUID id,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.success(accountService.ledger(id, month, from, to, page, size));
    }

    /** Lưu thông tin sổ tiết kiệm (ngày gửi, kỳ hạn, lãi suất). */
    @PutMapping("/{id}/savings")
    public ApiResponse<SavingsInfoDTO> saveSavings(@PathVariable UUID id,
                                                   @Valid @RequestBody SavingsDetailRequest request) {
        return ApiResponse.success(accountService.saveSavings(id, request));
    }

    /** Tất toán sổ tiết kiệm: chuyển gốc và ghi lãi vào tài khoản nhận. */
    @PostMapping("/{id}/settle")
    public ApiResponse<SettleSavingsResultDTO> settle(@PathVariable UUID id,
                                                      @Valid @RequestBody SettleSavingsRequest request) {
        return ApiResponse.success(savingsService.settle(id, request));
    }
}
