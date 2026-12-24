package com.familyfinance.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Kết quả chấp nhận gợi ý định kỳ. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AcceptSuggestionResultDTO {
    private TransactionResponse transaction;
    private SuggestionDTO suggestion;
}
