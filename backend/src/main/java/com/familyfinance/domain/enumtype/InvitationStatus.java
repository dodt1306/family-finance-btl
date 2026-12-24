package com.familyfinance.domain.enumtype;

/** 010 data-model §4: trạng thái lời mời. EXPIRED được tính khi đọc nếu PENDING đã quá hạn. */
public enum InvitationStatus {
    PENDING, USED, REVOKED, EXPIRED
}
