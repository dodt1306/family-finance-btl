package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Đối soát một khoản nợ: số còn lại cache so với giá trị tính từ lịch sử (kỳ vọng diff = 0, 003 FR-015). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LiabilityReconciliationDTO {
    private UUID liabilityId;
    private String name;
    private Long cachedRemaining;
    private Long ledgerRemaining;
    private Long diff;
}
