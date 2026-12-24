package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Body của POST /api/months/{month}/reopen. */
@Data
public class ReopenRequest {

    @NotBlank(message = "Mở lại tháng phải có lý do")
    private String reason;
}
