package com.familyfinance.domain.enumtype;

/** Loại biến động số gốc khoản nợ (liability_movements.kind). */
public enum LiabilityMovementKind {
    INITIAL_PRINCIPAL, ORDER_ATTACH, ORDER_DETACH, MIGRATION_ADJUST,
    /** Điều chỉnh tay có lý do: bổ sung điều khoản vay hoặc đối chiếu dư nợ ngân hàng (004). */
    MANUAL_ADJUST
}
