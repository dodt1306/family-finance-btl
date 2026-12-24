package com.familyfinance.dto.gmail;

import com.familyfinance.domain.enumtype.OAuthPurpose;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Bắt đầu liên kết / kết nối lại Gmail (009 data-model §10, research R2a). */
@Data
public class OAuthStartRequest {

    @NotNull(message = "Thiếu mục đích liên kết")
    private OAuthPurpose purpose;

    private Long linkId;

    /** window.location.origin của trang đang mở; phải nằm trong danh sách cho phép. */
    @NotBlank(message = "Thiếu địa chỉ ứng dụng")
    @Size(max = 255)
    private String returnOrigin;

    /** Kết nối lại thì phải chỉ rõ liên kết cũ. */
    @JsonIgnore
    @AssertTrue(message = "Kết nối lại cần linkId")
    public boolean isLinkIdValid() {
        return purpose != OAuthPurpose.RECONNECT || linkId != null;
    }
}
