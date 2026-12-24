package com.familyfinance.mapper;

import com.familyfinance.domain.entity.LoanTermChange;
import com.familyfinance.domain.entity.LoanTerms;
import com.familyfinance.dto.InstallmentDTO;
import com.familyfinance.dto.LoanTermsDTO;
import com.familyfinance.dto.TermChangeDTO;
import com.familyfinance.service.loan.Installment;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/** Chuyển đổi giữa entity và DTO; MapStruct sinh phần cài đặt khi biên dịch. */
@Mapper(componentModel = "spring")
public interface LoanMapper {

    /** Lãi suất / gốc mỗi kỳ hiện hành và số kỳ do LoanService gán (giá trị tính ra). */
    @Mapping(target = "installmentCount", ignore = true)
    @Mapping(target = "currentRate", ignore = true)
    @Mapping(target = "currentInstallmentPrincipal", ignore = true)
    LoanTermsDTO toDto(LoanTerms terms);

    /** Một lần thay đổi lãi suất / gốc mỗi kỳ. */
    @Mapping(target = "createdByName", ignore = true)
    TermChangeDTO toDto(LoanTermChange change);

    /** Danh sách thay đổi điều khoản vay. */
    List<TermChangeDTO> toTermChangeDtos(List<LoanTermChange> changes);

    /** Trạng thái và số đã trả do LoanService gán (research R5). */
    @Mapping(target = "total", expression = "java(installment.total())")
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "paidPrincipal", ignore = true)
    @Mapping(target = "paidInterest", ignore = true)
    @Mapping(target = "paidDate", ignore = true)
    @Mapping(target = "overdueDays", ignore = true)
    InstallmentDTO toDto(Installment installment);
}
