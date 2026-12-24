package com.familyfinance.dto.family;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** 010 contracts §C.4: đổi tên gia đình, 2–60 ký tự sau khi bỏ khoảng trắng đầu/cuối. */
@Data
public class RenameFamilyRequest {

    @NotBlank(message = "Vui lòng nhập tên gia đình")
    @Pattern(regexp = "^\\s*\\S.{0,58}\\S\\s*$", message = "Tên gia đình gồm 2–60 ký tự")
    private String name;
}
