package com.familyfinance.dto;

import lombok.Data;

import java.util.List;
import java.util.UUID;

/** GET /api/liabilities/{id}/schedule: điều khoản, dư nợ, lãi cộng dồn, lịch trả (US1, FR-015). */
@Data
public class LoanDetailDTO {
    private UUID liabilityId;
    private String name;
    private String creditorType;
    private LoanTermsDTO terms;
    /** Dư nợ hệ thống (003): Σ biến động gốc - Σ gốc đã trả. */
    private long remaining;
    /** Lãi cộng dồn đến hôm nay của kỳ đang chạy (FR-007). */
    private long accruedInterest;
    private int accruedDays;
    private long interestPaidTotal;
    /** Số kỳ còn lại (không tính kỳ đã trả trước khi theo dõi). */
    private int remainingInstallments;
    private List<InstallmentDTO> installments;
    private List<TermChangeDTO> termChanges;
}
