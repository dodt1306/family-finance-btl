package com.familyfinance.dto;

import lombok.Data;

import java.util.UUID;

/**
 * Tài khoản trả cho frontend (GET/POST /api/accounts). Cùng tên/kiểu trường JSON với entity
 * Account trước đây; {@code balance} nay là số dư tính từ sổ cái, không phải cache (FR-008).
 */
@Data
public class AccountResponse {
    private UUID id;
    private UUID familyId;
    private String name;
    private String type;
    private Long balance;

    /* 007: trường mới (chỉ thêm, Nguyên tắc I). */
    private String note;
    private boolean closed;
    private Integer version;
    /** Số quỹ đang mở thuộc tài khoản. */
    private long fundCount;
}
