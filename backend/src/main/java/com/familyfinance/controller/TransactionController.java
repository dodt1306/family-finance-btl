package com.familyfinance.controller;

import com.familyfinance.dto.AdjustRequest;
import com.familyfinance.dto.AdjustResultDTO;
import com.familyfinance.dto.AdjustmentItemDTO;
import com.familyfinance.dto.UndoAdjustmentRequest;
import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.LedgerEntryDTO;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import com.familyfinance.service.TransactionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** API giao dịch thu, chi, chuyển khoản và điều chỉnh tháng đã chốt. */
@RestController
@RequestMapping("/api/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService engine;

    /** Tạo (id mới) hoặc sửa (id đã có) — sửa ghi bút toán đảo + thay thế, id giữ nguyên. */
    @PostMapping
    public ApiResponse<TransactionResponse> save(@Valid @RequestBody TransactionRequest transaction) {
        return ApiResponse.success(engine.save(transaction));
    }

    /** Hủy giao dịch: ghi bút toán đảo, giao dịch chuyển sang VOIDED (không xóa). */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable UUID id,
                                    @RequestParam(required = false) Integer expectedVersion) {
        engine.delete(id, expectedVersion);
        return ApiResponse.success();
    }

    /** Giao dịch đang hiệu lực đi ra từ một tài khoản. */
    @GetMapping("/findByAccountFrom")
    public ApiResponse<List<TransactionResponse>> findByAccountFrom(@RequestParam UUID accountFrom) {
        return ApiResponse.success(engine.findByAccountFrom(accountFrom));
    }

    /** Lịch sử bút toán của giao dịch (gốc, đảo, thay thế, điều chỉnh). */
    @GetMapping("/{id}/history")
    public ApiResponse<List<LedgerEntryDTO>> history(@PathVariable UUID id) {
        return ApiResponse.success(engine.history(id));
    }

    /** Điều chỉnh giao dịch thuộc kỳ đã khóa: ghi vào tháng đang mở, giữ nguyên bản chốt cũ. */
    @PostMapping("/{id}/adjust")
    public ApiResponse<AdjustResultDTO> adjust(@PathVariable UUID id, @Valid @RequestBody AdjustRequest request) {
        return ApiResponse.success(engine.adjust(id, request));
    }

    /** 012: hoàn tác điều chỉnh đang hiệu lực của giao dịch gốc {id} (chỉ ghi thêm bút toán). */
    @PostMapping("/{id}/adjust/undo")
    public ApiResponse<AdjustResultDTO> undoAdjustment(@PathVariable UUID id,
                                                       @Valid @RequestBody UndoAdjustmentRequest request) {
        return ApiResponse.success(engine.undoAdjustment(id, request));
    }

    /** 012: điều chỉnh kỳ trước đang hiệu lực của tháng (kể cả điều chỉnh chỉ hủy, không có giao dịch thay thế). */
    @GetMapping("/adjustments")
    public ApiResponse<List<AdjustmentItemDTO>> adjustments(@RequestParam String month) {
        if (month == null || !month.matches("^\\d{4}-(0[1-9]|1[0-2])$")) {
            throw new IllegalArgumentException("Tháng phải có dạng YYYY-MM");
        }
        return ApiResponse.success(engine.liveAdjustments(month));
    }
}
