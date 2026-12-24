package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.RecurringKind;
import com.familyfinance.domain.enumtype.SuggestionStatus;
import com.familyfinance.domain.enumtype.TransactionType;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** Một gợi ý cố định (mục, tháng) — giá trị suy ra, không lưu (contracts B2). */
@Data
public class SuggestionDTO {
    private UUID recurringItemId;
    private String month;
    private String name;
    private RecurringKind kind;
    private TransactionType type;
    private OwnerType ownerType;
    private long amount;
    private LocalDate suggestedDate;
    private UUID accountFrom;
    private UUID accountTo;
    private UUID fundId;
    private UUID liabilityId;
    private String note;
    private SuggestionStatus status;
    /** Tháng của gợi ý đã khóa sổ: chỉ ghi được vào tháng hiện tại (research R6). */
    private boolean periodClosed;
    /** Tài khoản / quỹ / khoản nợ của mục không còn dùng được: phải chọn lại (research R11). */
    private boolean needsTarget;
    private Integer decisionVersion;
    private UUID transactionId;
}
