package com.familyfinance.controller;

import com.familyfinance.dto.ApiResponse;
import com.familyfinance.dto.LiabilityReconciliationDTO;
import com.familyfinance.dto.ReconciliationDTO;
import com.familyfinance.service.LedgerReconciliationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** API đối soát sổ cái. */
@RestController
@RequestMapping("/api/ledger")
@RequiredArgsConstructor
public class LedgerController {

    private final LedgerReconciliationService reconciliationService;

    /** Số dư cache so với tổng sổ cái của từng tài khoản thuộc gia đình hiện tại. */
    @GetMapping("/reconciliation")
    public ApiResponse<List<ReconciliationDTO>> reconciliation() {
        return ApiResponse.success(reconciliationService.reconcile());
    }

    /** Số nợ còn lại cache so với giá trị tính từ biến động + sổ cái, từng khoản nợ của gia đình (003 FR-015). */
    @GetMapping("/liability-reconciliation")
    public ApiResponse<List<LiabilityReconciliationDTO>> liabilityReconciliation() {
        return ApiResponse.success(reconciliationService.reconcileLiabilities());
    }
}
