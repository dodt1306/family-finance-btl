package com.familyfinance.mapper;

import com.familyfinance.domain.entity.Liability;
import com.familyfinance.dto.LiabilityResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface LiabilityMapper {

    /** Số gốc, số còn lại, trạng thái do LiabilityService gán bằng giá trị tính ra, không lấy cache. */
    @Mapping(target = "principalAmount", ignore = true)
    @Mapping(target = "remainingAmount", ignore = true)
    @Mapping(target = "status", ignore = true)
    LiabilityResponse toResponse(Liability liability);
}
