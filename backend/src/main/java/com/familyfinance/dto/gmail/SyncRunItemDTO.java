package com.familyfinance.dto.gmail;

import com.familyfinance.domain.enumtype.GmailRunItemOutcome;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Một email đã xử lý trong lượt. */
@Data
@NoArgsConstructor
public class SyncRunItemDTO {
    private Long messageRef;
    private String subject;
    private Instant receivedAt;
    private GmailRunItemOutcome outcome;
    private ReasonDTO reason;
    private Integer orderId;
    /** Mã đơn Shopee, dùng để mở đơn ở trang Đơn hàng. */
    private String orderCode;
    private Boolean autoAttached;
}
