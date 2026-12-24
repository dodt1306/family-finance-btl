package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/** Một phần trong cơ cấu chi tiêu. */
@Data
@AllArgsConstructor
public class ExpenseBreakdownItem {
    private String category;
    private long amount;
}