package com.familyfinance.controller;

import com.familyfinance.dto.AcceptSuggestionRequest;
import com.familyfinance.dto.AcceptSuggestionResultDTO;
import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.SuggestionDTO;
import com.familyfinance.dto.SuggestionDecisionRequest;
import com.familyfinance.dto.SuggestionListDTO;
import com.familyfinance.service.RecurringSuggestionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Gợi ý thu chi cố định (spec 005 US2, contracts B2). "Hôm nay" do service lấy từ Clock. */
@RestController
@RequestMapping("/api/recurring-suggestions")
@RequiredArgsConstructor
public class RecurringSuggestionController {

    private final RecurringSuggestionService service;

    /** Các gợi ý thu chi cần xử lý. */
    @GetMapping
    public ApiResponse<SuggestionListDTO> list(@RequestParam(required = false) String month) {
        return ApiResponse.success(service.list(month));
    }

    /** Chấp nhận gợi ý và ghi giao dịch. */
    @PostMapping("/accept")
    public ApiResponse<AcceptSuggestionResultDTO> accept(@Valid @RequestBody AcceptSuggestionRequest req) {
        return ApiResponse.success(service.accept(req));
    }

    /** Bỏ qua gợi ý của tháng. */
    @PostMapping("/skip")
    public ApiResponse<SuggestionDTO> skip(@Valid @RequestBody SuggestionDecisionRequest req) {
        return ApiResponse.success(service.skip(req));
    }

    /** Bỏ trạng thái "bỏ qua" để gợi ý hiện lại. */
    @PostMapping("/unskip")
    public ApiResponse<SuggestionDTO> unskip(@Valid @RequestBody SuggestionDecisionRequest req) {
        return ApiResponse.success(service.unskip(req));
    }
}
