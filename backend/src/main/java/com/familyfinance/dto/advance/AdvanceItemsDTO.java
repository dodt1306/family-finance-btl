package com.familyfinance.dto.advance;

import com.familyfinance.dto.WarningDTO;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * 011 contracts/api.md §B.1 (danh sách khoản) và §B.3 (kết quả hoàn trả: thêm {@code transaction}, {@code warnings}).
 * {@code summary} luôn tính trên mọi khoản, không phụ thuộc bộ lọc.
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AdvanceItemsDTO {

    private AccountRef account;

    private Summary summary;

    private List<AdvanceItemDTO> items;

    /** Chỉ có trong response của POST …/repay. */
    private RepayTransaction transaction;

    /** Chỉ có trong response của POST …/repay. */
    private List<WarningDTO> warnings;

    /** Thông tin tài khoản tạm ứng. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AccountRef {
        private UUID id;
        private String name;
        private long balance;
    }

    /** Tổng hợp số đã ứng, đã hoàn và còn lại. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Summary {
        private long totalAdvanced;
        private long totalRepaid;
        private long totalRemaining;
        private long unallocated;
    }

    /** Giao dịch hoàn trả vừa ghi. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RepayTransaction {
        private UUID id;
        private long amount;
        private LocalDate date;
        private String closingMonth;
        private Integer version;
    }
}
