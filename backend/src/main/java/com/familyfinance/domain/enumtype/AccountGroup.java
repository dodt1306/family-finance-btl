package com.familyfinance.domain.enumtype;

/**
 * Nhóm tài khoản dùng để phân loại tiền vào / tiền ra (research R2).
 * Ánh xạ phải khớp hàm SQL fn_account_group.
 */
public enum AccountGroup {
    SPENDABLE,
    RESERVE,
    ADVANCE;

    /** Nhóm tương ứng của một loại tài khoản. */
    public static AccountGroup of(AccountType type) {
        if (type == null) {
            return SPENDABLE;
        }
        return switch (type) {
            case SALARY, CASH, BANK -> SPENDABLE;
            case SAVINGS, FUND -> RESERVE;
            case ADVANCE -> ADVANCE;
        };
    }
}
