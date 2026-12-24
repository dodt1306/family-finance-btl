package com.familyfinance.mapper;

import com.familyfinance.domain.entity.Account;
import com.familyfinance.dto.AccountOverviewDTO;
import com.familyfinance.dto.AccountResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface AccountMapper {

    /** balance được AccountService gán bằng số dư sổ cái, không lấy từ cache. */
    @Mapping(target = "balance", ignore = true)
    @Mapping(target = "fundCount", ignore = true)
    @Mapping(target = "closed", expression = "java(account.getClosedAt() != null)")
    AccountResponse toResponse(Account account);

    /** 007: dòng tài khoản trên trang tổng quan; số liệu tính ra do AccountService gán. */
    @Mapping(target = "balance", ignore = true)
    @Mapping(target = "fundCount", ignore = true)
    @Mapping(target = "monthIn", ignore = true)
    @Mapping(target = "monthOut", ignore = true)
    @Mapping(target = "savings", ignore = true)
    @Mapping(target = "closed", expression = "java(account.getClosedAt() != null)")
    AccountOverviewDTO.Item toOverviewItem(Account account);
}
