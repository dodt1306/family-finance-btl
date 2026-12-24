package com.familyfinance.mapper;

import com.familyfinance.domain.entity.MonthlyClosing;
import com.familyfinance.domain.enumtype.AccountGroup;
import com.familyfinance.domain.enumtype.AccountType;
import com.familyfinance.dto.ClosingAccountBalanceDTO;
import com.familyfinance.dto.ClosingDTO;
import com.familyfinance.dto.ClosingHistoryItemDTO;
import com.familyfinance.repository.AccountBalanceRow;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.List;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface MonthlyClosingMapper {

    /** Bản chốt cho giao diện; số dư tài khoản và lịch sử do service gán. */
    @Mapping(target = "closingId", source = "id")
    @Mapping(target = "carryOver", source = "carryOverToNext")
    @Mapping(target = "periodStatus", ignore = true)
    @Mapping(target = "canClose", ignore = true)
    @Mapping(target = "blockingReason", ignore = true)
    @Mapping(target = "latestClosedMonth", ignore = true)
    @Mapping(target = "accounts", ignore = true)
    @Mapping(target = "history", ignore = true)
    ClosingDTO toClosingDto(MonthlyClosing closing);

    /** Một dòng lịch sử chốt. */
    @Mapping(target = "closingId", source = "id")
    ClosingHistoryItemDTO toHistoryItem(MonthlyClosing closing);

    /** Danh sách lịch sử chốt. */
    List<ClosingHistoryItemDTO> toHistoryItems(List<MonthlyClosing> closings);

    /** Số dư một tài khoản tại lần chốt. */
    @Mapping(target = "group", source = "accountType", qualifiedByName = "accountGroup")
    ClosingAccountBalanceDTO toAccountDto(AccountBalanceRow row);

    /** Số dư các tài khoản tại lần chốt. */
    List<ClosingAccountBalanceDTO> toAccountDtos(List<AccountBalanceRow> rows);

    /** Nhóm tài khoản suy ra từ loại. */
    @Named("accountGroup")
    default String accountGroup(String accountType) {
        return accountType == null ? null : AccountGroup.of(AccountType.valueOf(accountType)).name();
    }
}
