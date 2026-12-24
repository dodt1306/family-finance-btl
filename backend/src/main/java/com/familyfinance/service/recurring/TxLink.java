package com.familyfinance.service.recurring;

import java.util.UUID;

/** Giao dịch trong chuỗi điều chỉnh: còn ACTIVE không, và nó thay thế (adjusts) giao dịch nào. */
public record TxLink(UUID id, boolean active, UUID adjustsTransactionId) {
}
