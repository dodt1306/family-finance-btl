package com.familyfinance.domain.enumtype;

/** 010 data-model §3: lý do thu hồi phiên đăng nhập. */
public enum SessionRevokeReason {
    LOGOUT, LOGOUT_OTHERS, PASSWORD_CHANGED, PASSWORD_RESET
}
