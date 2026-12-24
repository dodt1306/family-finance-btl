package com.familyfinance.mapper;

import com.familyfinance.dto.ReconciliationDTO;
import com.familyfinance.repository.ReconciliationRow;
import org.mapstruct.Mapper;

import java.util.List;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface ReconciliationMapper {

    /** Một dòng đối soát. */
    ReconciliationDTO toDto(ReconciliationRow row);

    /** Danh sách đối soát. */
    List<ReconciliationDTO> toDtos(List<ReconciliationRow> rows);
}
