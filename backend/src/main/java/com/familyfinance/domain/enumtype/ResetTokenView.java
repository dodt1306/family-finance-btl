package com.familyfinance.domain.enumtype;

/** 010 contracts §B: trạng thái token đặt lại mật khẩu trả cho client (gồm cả giá trị tính khi đọc). */
public enum ResetTokenView {
    VALID, EXPIRED, USED, SUPERSEDED, NOT_FOUND
}
