package com.familyfinance.mapper;

import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.dto.TransactionRequest;
import com.familyfinance.dto.TransactionResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface TransactionMapper {

    /** Các cột trạng thái / phiên bản / dấu vết chỉ stored procedure ghi. */
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "voidedAt", ignore = true)
    @Mapping(target = "voidedBy", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "adjustsTransactionId", ignore = true)
    Transaction toEntity(TransactionRequest request);

    /** Giao dịch cho giao diện. */
    @org.mapstruct.Mapping(target = "warnings", ignore = true)
    TransactionResponse toResponse(Transaction transaction);

    /** Danh sách giao dịch. */
    List<TransactionResponse> toResponses(List<Transaction> transactions);
}
