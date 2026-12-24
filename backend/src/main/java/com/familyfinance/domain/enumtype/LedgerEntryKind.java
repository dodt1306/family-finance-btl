package com.familyfinance.domain.enumtype;

/** Loại bút toán sổ cái: ghi lần đầu, đảo, ghi lại sau khi sửa, điều chỉnh, số dư đầu kỳ. */
public enum LedgerEntryKind {
    ORIGINAL,
    REVERSAL,
    REPLACEMENT,
    ADJUSTMENT,
    OPENING
}
