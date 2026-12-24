package com.familyfinance.dto.gmail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Số việc cần người dùng xử lý — dấu cảnh báo trên mục "Cài đặt" (009 FR-003). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ActionRequiredDTO {
    private long needsReconnect;
    private long persistentErrors;
    /** "Cần bạn xử lý": email đã tự xử lý đủ số lần mà vẫn lỗi. */
    private long exhaustedEmails;
    private long total;
}
