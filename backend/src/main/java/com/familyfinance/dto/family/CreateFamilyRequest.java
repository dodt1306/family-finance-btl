package com.familyfinance.dto.family;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.UUID;

/** 010 contracts §C.1: tạo gia đình. Tên 2–60 ký tự sau khi bỏ khoảng trắng đầu/cuối (FR-007). */
@Data
public class CreateFamilyRequest {

    @NotBlank(message = "Vui lòng nhập tên gia đình")
    @Pattern(regexp = "^\\s*\\S.{0,58}\\S\\s*$", message = "Tên gia đình gồm 2–60 ký tự")
    private String name;

    private UUID requestId;
}
