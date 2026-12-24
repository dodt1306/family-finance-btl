package com.familyfinance.mapper;

import com.familyfinance.domain.entity.LedgerEntry;
import com.familyfinance.dto.LedgerEntryDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface LedgerEntryMapper {

    /** Một bút toán. */
    @Mapping(target = "entryId", source = "id")
    @Mapping(target = "version", source = "transactionVersion")
    @Mapping(target = "createdByName", ignore = true)
    LedgerEntryDTO toDto(LedgerEntry entry);

    /** Danh sách bút toán. */
    List<LedgerEntryDTO> toDtos(List<LedgerEntry> entries);
}
