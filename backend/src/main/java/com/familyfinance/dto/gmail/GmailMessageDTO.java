package com.familyfinance.dto.gmail;

import com.familyfinance.domain.enumtype.GmailMessageStatus;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Một email trong danh sách "Email lỗi" (009 contracts/api.md §E). */
@Data
@NoArgsConstructor
public class GmailMessageDTO {
    private Long id;
    /** null nếu hộp thư đã bị hủy liên kết (khi đó chỉ còn "Bỏ qua"). */
    private Long linkId;
    private String mailboxEmail;
    private String subject;
    private Instant receivedAt;
    private GmailMessageStatus status;
    private int attempts;
    private int maxAutoAttempts;
    /** Hệ thống sẽ tự xử lý lại ở lượt sau. */
    private boolean autoRetryPending;
    /** "Cần bạn xử lý": đã tự xử lý đủ số lần mà vẫn lỗi. */
    private boolean needsUser;
    private ReasonDTO reason;
    private Instant lastAttemptAt;
}
