package com.familyfinance.dto.gmail;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Lý do lỗi: mã ổn định + câu tiếng Việt (009 FR-025). {@code at} chỉ có với lỗi gần nhất của liên kết. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ReasonDTO {
    private String code;
    private String message;
    private Instant at;
}
