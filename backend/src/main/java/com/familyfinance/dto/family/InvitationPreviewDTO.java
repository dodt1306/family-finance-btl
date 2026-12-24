package com.familyfinance.dto.family;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 010 contracts §D: xem trước lời mời (public). Lời mời không còn hiệu lực chỉ có status.
 * viewer chỉ có khi request mang phiên hợp lệ.
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class InvitationPreviewDTO {
    private String status;
    private String familyName;
    private String inviterName;
    private String role;
    private Instant expiresAt;
    private Viewer viewer;

    /** Tình trạng của người đang xem lời mời. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Viewer {
        /** NO_FAMILY / SAME_FAMILY / OTHER_FAMILY */
        private String status;
        private String familyName;
    }
}
