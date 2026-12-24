package com.familyfinance.dto.gmail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Hộp thư bị bỏ qua khi đồng bộ tất cả và lý do. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SkippedLinkDTO {
    private Long linkId;
    private ReasonDTO reason;
}
