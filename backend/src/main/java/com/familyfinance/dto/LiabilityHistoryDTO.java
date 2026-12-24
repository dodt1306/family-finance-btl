package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/** GET /api/liabilities/{id}/history: lịch sử đầy đủ một khoản nợ (spec 003 FR-010). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LiabilityHistoryDTO {
    private UUID liabilityId;
    private long principal;
    private long paid;
    private long remaining;
    private String status;
    private List<LiabilityHistoryItemDTO> items;
}
