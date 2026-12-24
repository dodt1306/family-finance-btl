package com.familyfinance.dto.gmail;

import com.familyfinance.domain.enumtype.GmailRunItemOutcome;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Kết quả "Thử lại" một email. outcome = FAILED là kết quả nghiệp vụ, không phải lỗi request. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RetryResultDTO {
    private GmailMessageDTO message;
    private UUID runId;
    private GmailRunItemOutcome outcome;
    private Integer orderId;
    private String orderCode;
}
