package com.familyfinance.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** PUT /api/accounts/{id}/savings. version null = tạo mới. */
@Data
public class SavingsDetailRequest {
    @Size(max = 60, message = "Số sổ tối đa 60 ký tự")
    private String depositNo;

    @Size(max = 120, message = "Tên ngân hàng tối đa 120 ký tự")
    private String bank;

    private LocalDate depositDate;

    @Min(value = 1, message = "Kỳ hạn tối thiểu 1 tháng")
    @Max(value = 120, message = "Kỳ hạn tối đa 120 tháng")
    private Integer termMonths;

    @DecimalMin(value = "0", message = "Lãi suất không âm")
    @DecimalMax(value = "100", message = "Lãi suất tối đa 100%/năm")
    private BigDecimal annualRate;

    private Integer version;
}
