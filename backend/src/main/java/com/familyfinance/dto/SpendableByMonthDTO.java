package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/** Số tiền có thể chi của một tháng. */
@Data
@AllArgsConstructor
public class SpendableByMonthDTO {
    private String month;
    private long income;
    private long expense;
    private long transfer;
    private long carryOver;
    private long spendable;
}