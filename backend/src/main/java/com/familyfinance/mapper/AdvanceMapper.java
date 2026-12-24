package com.familyfinance.mapper;

import com.familyfinance.dto.advance.AdvanceItemDTO;
import com.familyfinance.repository.AdvanceAllocationRepo;
import com.familyfinance.service.advance.AdvanceAllocationCalculator;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** 011: dòng khoản tạm ứng (fn_advance_items) + trạng thái tính ra → AdvanceItemDTO. */
@Mapper(componentModel = "spring")
public interface AdvanceMapper {

    /** Ghép khoản ứng với tình trạng hoàn trả đã tính. */
    @Mapping(target = "itemType", source = "row.itemType")
    @Mapping(target = "itemId", source = "row.itemId")
    @Mapping(target = "date", source = "row.date")
    @Mapping(target = "closingMonth", source = "row.closingMonth")
    @Mapping(target = "transactionVersion", source = "row.version")
    @Mapping(target = "amount", source = "state.amount")
    @Mapping(target = "paid", source = "state.paid")
    @Mapping(target = "remaining", source = "state.remaining")
    @Mapping(target = "status", source = "state.status")
    @Mapping(target = "description", source = "description")
    AdvanceItemDTO toItem(AdvanceAllocationRepo.ItemRow row, AdvanceAllocationCalculator.ItemState state,
                          String description);
}
