package com.familyfinance.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/** Khung phản hồi chung của mọi API: status, code, message, data. */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiResponse<T> {

    private String status;  // "success" | "error"
    private String code;    // error code (only when error)
    private String message; // error message (only when error)
    private T data;         // response data (only when success)

    // Success response with data
    public static <T> ApiResponse<T> success(T data) {
        ApiResponse<T> response = new ApiResponse<>();
        response.setStatus("success");
        response.setData(data);
        return response;
    }

    // Success response without data
    public static <T> ApiResponse<T> success() {
        ApiResponse<T> response = new ApiResponse<>();
        response.setStatus("success");
        return response;
    }

    // Error response
    public static <T> ApiResponse<T> error(String code, String message) {
        ApiResponse<T> response = new ApiResponse<>();
        response.setStatus("error");
        response.setCode(code);
        response.setMessage(message);
        return response;
    }
}

