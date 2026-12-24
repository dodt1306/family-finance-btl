package com.familyfinance.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Danh sách gợi ý định kỳ. */
@Data
public class SuggestionListDTO {
    private List<SuggestionDTO> items = new ArrayList<>();
    private long totalIncome;
    /** Chi tiêu + trích quỹ + trả nợ đang chờ. */
    private long totalExpense;
    private String currentMonth;
}
