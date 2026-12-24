package com.familyfinance.service;

/**
 * 013: trạng thái khoản nợ tính từ số gốc và số còn lại, cùng quy tắc với fn_refresh_liability.
 * Đã trả xong = đã từng có nợ (gốc > 0) và còn lại 0; khoản mới tạo 0 đồng (chưa gắn đơn) vẫn ACTIVE.
 */
public final class LiabilityStatusRule {

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private LiabilityStatusRule() {
    }

    /** Đã trả hết: còn lại 0 và đã từng có gốc. */
    public static boolean isPaidOff(long principal, long remaining) {
        return remaining == 0 && principal > 0;
    }

    /** Trạng thái theo số gốc và số còn lại. */
    public static String of(long principal, long remaining) {
        return isPaidOff(principal, remaining) ? "PAID_OFF" : "ACTIVE";
    }
}
