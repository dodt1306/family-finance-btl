package com.familyfinance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** Body của POST /api/liabilities/{id}/pay và /pay/update. Tên trường JSON giữ nguyên. */
@Data
public class PayLiabilityRequest {
    private UUID familyId;

    /** Bắt buộc với /pay/update (kiểm tra trong service vì dùng chung DTO với /pay). */
    private UUID transactionId;

    private UUID accountFrom;
    private UUID fundId;        // NULL nếu trả trực tiếp

    @NotNull(message = "Số tiền là bắt buộc")
    @Positive(message = "Số tiền phải > 0")
    private Long amount;

    @NotNull(message = "Ngày giao dịch là bắt buộc")
    private LocalDate date;

    @NotBlank(message = "Tháng hạch toán là bắt buộc")
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Tháng hạch toán phải có dạng YYYY-MM")
    private String closingMonth;

    private String note;
    private String ownerType;

    @NotBlank(message = "Loại giao dịch là bắt buộc")
    private String type;

    /** Khóa chống ghi trùng do client sinh (mỗi lần mở form trả nợ). */
    private String requestId;

    /** Phiên bản của giao dịch trả nợ đang sửa (pay/update); lệch thì TX_VERSION_CONFLICT. */
    private Integer expectedVersion;
}
