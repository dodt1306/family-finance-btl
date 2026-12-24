package com.familyfinance.dto.gmail;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Đổi nhãn và/hoặc tạm dừng một liên kết (009 data-model §10). */
@Data
public class GmailLinkUpdateRequest {

    @Size(max = 50, message = "Nhãn tối đa 50 ký tự")
    private String label;

    private Boolean paused;

    /** Hợp lệ khi có ít nhất một trường cần sửa. */
    @JsonIgnore
    @AssertTrue(message = "Cần ít nhất một trường: label hoặc paused")
    public boolean isAnyField() {
        return label != null || paused != null;
    }
}
