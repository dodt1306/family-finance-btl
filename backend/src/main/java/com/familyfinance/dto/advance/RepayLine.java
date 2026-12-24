package com.familyfinance.dto.advance;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** 011: một dòng của lần hoàn trả — trả {@code amount} cho khoản tạm ứng {@code itemType}/{@code itemId}. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RepayLine {

    @NotBlank
    @Pattern(regexp = "TRANSACTION|OPENING", message = "itemType phải là TRANSACTION hoặc OPENING")
    private String itemType;

    @NotNull
    private UUID itemId;

    @NotNull
    @Min(value = 1, message = "Số tiền phải từ 1")
    private Long amount;
}
