package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.LiabilityHistoryDTO;
import com.familyfinance.dto.LiabilityResponse;
import com.familyfinance.dto.PayLiabilityRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.LiabilityService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** API khoản nợ: tạo, sửa, trả nợ, gắn / gỡ đơn mua trả sau. */
@RestController
@RequestMapping("/api/liabilities")
@RequiredArgsConstructor
public class LiabilityController {

    private final LiabilityService liabilityService;

    /** Trả nợ từ một tài khoản hoặc quỹ. */
    @PostMapping("/{id}/pay")
    public ApiResponse<TransactionResponse> pay(
            @PathVariable UUID id,
            @Valid @RequestBody PayLiabilityRequest req
    ) {
        return ApiResponse.success(liabilityService.pay(id, req));
    }

    /** Sửa một khoản trả nợ đã ghi. */
    @PostMapping("/{id}/pay/update")
    public ApiResponse<TransactionResponse> update(
            @PathVariable UUID id,
            @Valid @RequestBody PayLiabilityRequest req
    ) {
        return ApiResponse.success(liabilityService.updatePayment(id, req));
    }

    /** id = transactionId của khoản trả nợ. expectedVersion (tùy chọn) phát hiện sửa/xóa đồng thời. */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable UUID id,
                                    @RequestParam(required = false) Integer expectedVersion) {
        liabilityService.deletePayment(id, expectedVersion);
        return ApiResponse.success();
    }

    /** Gắn nhiều đơn hàng vào khoản nợ. */
    @PostMapping("/attach-multiple")
    public ApiResponse<String> attachMultiple(
            @RequestParam UUID liabilityId,
            @RequestBody List<Integer> orderIds
    ) {
        liabilityService.attachMultiple(liabilityId, orderIds);
        return ApiResponse.success("Attach thành công");
    }

    /** Gỡ nhiều đơn hàng khỏi khoản nợ. */
    @PostMapping("/detach-multiple")
    public ApiResponse<String>  detachMultiple(
            @RequestBody List<Integer> orderIds
    ) {
        liabilityService.detachMultiple(orderIds);
        return ApiResponse.success("Detach thành công");
    }

    /** Khoản nợ của gia đình đăng nhập; số gốc, số còn lại, trạng thái là giá trị tính ra (003 FR-004, FR-012). */
    @GetMapping
    public ApiResponse<List<LiabilityResponse>> list() {
        return ApiResponse.success(liabilityService.listForCurrentFamily());
    }

    /** 007: thêm khoản nợ không lịch (bố mẹ, cá nhân...). Chỉ ghi số nợ, không ghi tiền vào tài khoản. */
    @PostMapping
    public ApiResponse<LiabilityResponse> create(@Valid @RequestBody com.familyfinance.dto.LiabilityCreateRequest req) {
        return ApiResponse.success(liabilityService.create(req));
    }

    /** 007: sửa thông tin chung (tên, ghi chú, ngày hẹn trả, đơn vị cho vay); không đổi số tiền. */
    @PutMapping("/{id}")
    public ApiResponse<LiabilityResponse> update(@PathVariable UUID id,
                                                 @Valid @RequestBody com.familyfinance.dto.LiabilityUpdateRequest req) {
        return ApiResponse.success(liabilityService.update(id, req));
    }

    /** Lịch sử đầy đủ một khoản nợ: biến động số gốc + trả nợ (003 FR-010). */
    @GetMapping("/{id}/history")
    public ApiResponse<LiabilityHistoryDTO> history(@PathVariable UUID id) {
        return ApiResponse.success(liabilityService.history(id));
    }
}

