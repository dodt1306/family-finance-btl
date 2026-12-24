package com.familyfinance.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Điều khoản khoản vay kèm lãi suất / gốc mỗi kỳ đang hiệu lực. */
@Data
public class LoanTermsDTO {
    private String contractNo;
    private String lender;
    private long loanAmount;
    private LocalDate loanDate;
    private LocalDate maturityDate;
    private int paymentDay;
    private String currency;
    private long trackingStartBalance;
    private LocalDate trackingStartDueDate;
    private int installmentCount;
    private BigDecimal currentRate;
    private long currentInstallmentPrincipal;
}
