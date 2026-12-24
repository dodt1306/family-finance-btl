package com.familyfinance.ledger;

import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;

import java.time.LocalDate;
import java.util.UUID;

/** Dựng payload giống frontend gửi lên POST /api/transactions. */
final class TxFactory {

    private TxFactory() {
    }

    static TransactionRequest income(UUID to, long amount, String month) {
        return base(TransactionType.INCOME, amount, month, null, to);
    }

    static TransactionRequest expense(UUID from, long amount, String month) {
        return base(TransactionType.EXPENSE, amount, month, from, null);
    }

    static TransactionRequest transfer(UUID from, UUID to, long amount, String month) {
        return base(TransactionType.TRANSFER, amount, month, from, to);
    }

    static TransactionRequest base(TransactionType type, long amount, String month, UUID from, UUID to) {
        TransactionRequest t = new TransactionRequest();
        t.setType(type);
        t.setAmount(amount);
        t.setAccountFrom(from);
        t.setAccountTo(to);
        t.setDate(LocalDate.parse(month + "-05"));
        t.setClosingMonth(month);
        t.setOwnerType(OwnerType.FAMILY);
        t.setSource(TransactionSource.MANUAL);
        t.setNote(type + " " + amount);
        return t;
    }

    /** Bản sao để gửi lại như một lần "sửa" (cùng id, kèm phiên bản đang sửa). */
    static TransactionRequest edit(TransactionResponse saved, long newAmount) {
        return edit(saved, newAmount, saved.getClosingMonth());
    }

    /** Sửa kèm đổi tháng hạch toán. */
    static TransactionRequest edit(TransactionResponse saved, long newAmount, String month) {
        TransactionRequest t = base(saved.getType(), newAmount, month, saved.getAccountFrom(), saved.getAccountTo());
        t.setId(saved.getId());
        t.setExpectedVersion(saved.getVersion());
        return t;
    }
}
