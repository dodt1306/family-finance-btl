package com.familyfinance.dto.auth;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 010 contracts §B: trạng thái liên kết đặt lại; username chỉ có khi VALID. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ResetTokenStatusDTO {
    private String status;
    private String username;
}
