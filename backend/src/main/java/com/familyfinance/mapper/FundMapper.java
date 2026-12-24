package com.familyfinance.mapper;

import com.familyfinance.domain.entity.Fund;
import com.familyfinance.dto.FundOverviewDTO;
import com.familyfinance.dto.FundResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface FundMapper {

    /** balance do FundService gán từ fn_fund_balance. */
    @Mapping(target = "balance", ignore = true)
    @Mapping(target = "closed", expression = "java(fund.getClosedAt() != null)")
    FundResponse toResponse(Fund fund);

    /** 007: thẻ quỹ trên trang Quỹ; số dư, chi tháng, tiến độ do FundService gán. */
    @Mapping(target = "balance", ignore = true)
    @Mapping(target = "monthSpent", ignore = true)
    @Mapping(target = "progressPct", ignore = true)
    @Mapping(target = "locked", expression = "java(Boolean.TRUE.equals(fund.getLocked()))")
    @Mapping(target = "closed", expression = "java(fund.getClosedAt() != null)")
    FundOverviewDTO.Item toOverviewItem(Fund fund);
}
