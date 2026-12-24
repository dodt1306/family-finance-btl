package com.familyfinance.mapper;

import com.familyfinance.domain.entity.AutoConfig;
import com.familyfinance.domain.entity.Liability;
import com.familyfinance.dto.AutoConfigResponse;
import org.mapstruct.AfterMapping;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

/** 009 research R21: thay builder viết tay của AutoConfigService.toResponse (Nguyên tắc IV). */
@Mapper(componentModel = "spring")
public interface AutoConfigMapper {

    /** Cấu hình kèm thông tin khoản nợ đích. */
    @Mapping(target = "liabilityName", ignore = true)
    @Mapping(target = "liabilityStatus", ignore = true)
    AutoConfigResponse toResponse(AutoConfig config, @Context Liability liability);

    /** Gán tên và trạng thái khoản nợ nếu còn tồn tại. */
    @AfterMapping
    default void fillLiability(@MappingTarget AutoConfigResponse dto, @Context Liability liability) {
        if (liability != null) {
            dto.setLiabilityName(liability.getName());
            dto.setLiabilityStatus(liability.getStatus() == null ? null : liability.getStatus().name());
        }
    }
}
