package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/** Một khoản nợ trên màn hình quản lý nợ. currentInstallment null với khoản nợ không có lịch. */
@Data
public class DebtOverviewItemDTO {
    private UUID liabilityId;
    private String name;
    private String creditorType;
    private boolean hasLoanTerms;
    private String contractNo;
    private long remaining;
    private long interestPaidTotal;
    /** ACTIVE | PAID_OFF. */
    private String status;
    private InstallmentDTO currentInstallment;
    /** Số còn phải trả của currentInstallment (0 nếu đã trả). */
    private long dueAmount;

    /* 007: trường mới (chỉ thêm, Nguyên tắc I). */
    private long principalTotal;
    private long paidPrincipal;
    /** (principalTotal − remaining) / principalTotal, 0..1; null khi principalTotal = 0. */
    private Double progressPct;
    private java.math.BigDecimal currentRate;
    private java.time.LocalDate nextDueDate;
    private Integer remainingInstallments;
    private String lender;
    /** Ngày hẹn trả (liabilities.end_date), dùng cho khoản không lịch. */
    private java.time.LocalDate dueDate;
    /** ACTIVE | OVERDUE | PAID_OFF. */
    private String displayStatus;
    private int overdueDays;
    private Integer version;
    private String note;
}
