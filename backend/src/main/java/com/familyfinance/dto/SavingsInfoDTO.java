package com.familyfinance.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 007: thông tin sổ tiết kiệm + giá trị suy ra (ngày đáo hạn, lãi dự kiến, trạng thái). */
@Data
public class SavingsInfoDTO {
    private String depositNo;
    private String bank;
    private LocalDate depositDate;
    private Integer termMonths;
    private BigDecimal annualRate;
    private LocalDate maturityDate;
    private Long expectedInterest;
    /** NONE | ACTIVE | DUE_SOON | MATURED. */
    private String maturityStatus;
    private Long daysToMaturity;
    private Integer version;
}
