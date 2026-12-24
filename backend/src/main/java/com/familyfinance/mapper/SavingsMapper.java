package com.familyfinance.mapper;

import com.familyfinance.domain.entity.SavingsDetail;
import com.familyfinance.dto.SavingsInfoDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface SavingsMapper {

    /** Các giá trị suy ra (đáo hạn, lãi dự kiến, trạng thái) do AccountService gán từ SavingsCalculator. */
    @Mapping(target = "maturityDate", ignore = true)
    @Mapping(target = "expectedInterest", ignore = true)
    @Mapping(target = "maturityStatus", ignore = true)
    @Mapping(target = "daysToMaturity", ignore = true)
    SavingsInfoDTO toInfo(SavingsDetail detail);
}
