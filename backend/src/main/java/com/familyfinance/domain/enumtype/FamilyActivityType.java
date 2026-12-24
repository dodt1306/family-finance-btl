package com.familyfinance.domain.enumtype;

/** 010 data-model §5: loại mục nhật ký gia đình. */
public enum FamilyActivityType {
    FAMILY_CREATED,
    FAMILY_RENAMED,
    INVITATION_CREATED,
    INVITATION_REVOKED,
    INVITATION_EXPIRED,
    MEMBER_JOINED,
    ROLE_CHANGED,
    MEMBER_REMOVED,
    MEMBER_LEFT
}
