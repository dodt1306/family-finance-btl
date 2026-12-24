package com.familyfinance.dto.auth;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/** 010 contracts §B: kết quả kiểm tra trùng. null = giá trị sai định dạng (hoặc không được hỏi). */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AvailabilityDTO {
    private Boolean usernameAvailable;
    private Boolean emailAvailable;
}
