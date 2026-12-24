package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.DebtSource;
import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.RecurringKind;
import com.familyfinance.domain.enumtype.RecurringPatternType;
import com.familyfinance.domain.enumtype.TransactionType;
import lombok.Data;

import java.util.List;
import java.util.UUID;

/** Mục cố định trả về cho màn hình "Thu chi cố định" (contracts B1). */
@Data
public class RecurringItemDTO {
    private UUID id;
    private String name;
    private RecurringKind kind;
    private DebtSource debtSource;
    private TransactionType type;
    private OwnerType ownerType;
    private UUID accountFrom;
    private UUID accountTo;
    private UUID fundId;
    private UUID liabilityId;
    private RecurringPatternType patternType;
    private Long fixedAmount;
    private String startMonth;
    private List<Long> cycleAmounts;
    private int suggestionDay;
    private String note;
    private boolean active;
    private boolean archived;
    /** Dữ liệu cũ thiếu số tiền / chu kỳ lệch: không sinh gợi ý cho tới khi sửa. */
    private boolean invalid;
    /** Số tiền của tháng hiện tại (null nếu tháng hiện tại chưa có số tiền). */
    private Long currentMonthAmount;
    private Integer version;
}
