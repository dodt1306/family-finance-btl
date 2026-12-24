package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.advance.AdvanceItemsDTO;
import com.familyfinance.dto.advance.AdvanceRepayRequest;
import com.familyfinance.dto.advance.ItemRepaymentsDTO;
import com.familyfinance.dto.advance.MonthRepaymentsDTO;
import com.familyfinance.service.TransactionService;
import com.familyfinance.service.advance.AdvanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 011 contracts/api.md §B: hoàn trả tạm ứng theo từng giao dịch. Đọc qua AdvanceService; ghi qua
 * TransactionService (cửa ghi duy nhất). Gia đình lấy từ phiên đăng nhập.
 */
@RestController
@RequestMapping("/api/advances")
@RequiredArgsConstructor
public class AdvanceController {

    private final AdvanceService advanceService;
    private final TransactionService transactionService;

    /** §B.1: khoản tạm ứng kèm trạng thái; filter OPEN (mặc định) | PAID | ALL. */
    @GetMapping("/{accountId}/items")
    public ApiResponse<AdvanceItemsDTO> items(@PathVariable UUID accountId,
                                              @RequestParam(defaultValue = "OPEN") String filter) {
        return ApiResponse.success(advanceService.items(accountId, filter));
    }

    /** §B.2: các lần hoàn trả đã trả cho một khoản. */
    @GetMapping("/{accountId}/items/{itemType}/{itemId}/repayments")
    public ApiResponse<ItemRepaymentsDTO> itemRepayments(@PathVariable UUID accountId, @PathVariable String itemType,
                                                         @PathVariable UUID itemId) {
        return ApiResponse.success(advanceService.itemRepayments(accountId, itemType, itemId));
    }

    /** §B.3: hoàn trả các khoản đã chọn — một giao dịch chuyển tiền kèm phân bổ. */
    @PostMapping("/{accountId}/repay")
    public ApiResponse<AdvanceItemsDTO> repay(@PathVariable UUID accountId, @Valid @RequestBody AdvanceRepayRequest req) {
        return ApiResponse.success(transactionService.recordAdvanceRepay(accountId, req));
    }

    /**
     * §B.4: phân bổ của các giao dịch đi vào tài khoản tạm ứng trong tháng. Đường dẫn một đoạn ("/repayments")
     * không trùng với các đường dẫn "/{accountId}/…" (ít nhất hai đoạn).
     */
    @GetMapping("/repayments")
    public ApiResponse<MonthRepaymentsDTO> monthRepayments(@RequestParam String month) {
        return ApiResponse.success(advanceService.monthRepayments(month));
    }
}
