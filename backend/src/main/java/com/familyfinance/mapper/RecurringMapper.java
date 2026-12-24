package com.familyfinance.mapper;

import com.familyfinance.domain.entity.RecurringItem;
import com.familyfinance.domain.enumtype.DebtSource;
import com.familyfinance.domain.enumtype.RecurringKind;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.dto.RecurringItemDTO;
import com.familyfinance.dto.SuggestionDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface RecurringMapper {

    /** cycleAmounts, invalid, currentMonthAmount do RecurringItemService gán (giá trị tính ra). */
    @Mapping(target = "kind", expression = "java(kindOf(item))")
    @Mapping(target = "debtSource", expression = "java(debtSourceOf(item))")
    @Mapping(target = "archived", expression = "java(item.getArchivedAt() != null)")
    @Mapping(target = "cycleAmounts", ignore = true)
    @Mapping(target = "invalid", ignore = true)
    @Mapping(target = "currentMonthAmount", ignore = true)
    RecurringItemDTO toDto(RecurringItem item);

    /** Phần lấy từ mục; tháng, số tiền, ngày, trạng thái do RecurringSuggestionService gán. */
    @Mapping(target = "recurringItemId", source = "id")
    @Mapping(target = "kind", expression = "java(kindOf(item))")
    @Mapping(target = "month", ignore = true)
    @Mapping(target = "amount", ignore = true)
    @Mapping(target = "suggestedDate", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "periodClosed", ignore = true)
    @Mapping(target = "needsTarget", ignore = true)
    @Mapping(target = "decisionVersion", ignore = true)
    @Mapping(target = "transactionId", ignore = true)
    SuggestionDTO toSuggestion(RecurringItem item);

    /** data-model §1a, đúng thứ tự: khoản nợ → quỹ (TRANSFER) → thu nhập → chi tiêu. */
    default RecurringKind kindOf(RecurringItem item) {
        if (item.getLiabilityId() != null) {
            return RecurringKind.DEBT;
        }
        if (item.getType() == TransactionType.TRANSFER && item.getFundId() != null) {
            return RecurringKind.FUND;
        }
        if (item.getType() == TransactionType.INCOME) {
            return RecurringKind.INCOME;
        }
        return RecurringKind.EXPENSE;
    }

    /** Nguồn trả nợ của khoản định kỳ; null nếu không phải trả nợ. */
    default DebtSource debtSourceOf(RecurringItem item) {
        if (item.getLiabilityId() == null) {
            return null;
        }
        return item.getFundId() != null ? DebtSource.FUND : DebtSource.ACCOUNT;
    }
}
