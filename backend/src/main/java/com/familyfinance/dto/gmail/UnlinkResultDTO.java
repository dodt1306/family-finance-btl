package com.familyfinance.dto.gmail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** revoked = false: Google không phản hồi khi thu hồi quyền; giao diện nhắc người dùng tự thu hồi. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UnlinkResultDTO {
    private boolean revoked;
}
