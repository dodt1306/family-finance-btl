package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Body của POST /api/transactions (và phần "replacement" của POST /api/transactions/{id}/adjust).
 * Giữ nguyên tên trường JSON mà frontend đang gửi; requestId / expectedVersion là trường tùy chọn mới.
 */
@Data
public class TransactionRequest {

    /** Không có hoặc id mới = tạo; id đã có = sửa. */
    private UUID id;

    /** Giữ để tương thích; phải khớp gia đình của người đăng nhập. */
    private UUID familyId;

    @NotNull(message = "Ngày giao dịch là bắt buộc")
    private LocalDate date;

    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Tháng hạch toán phải có dạng YYYY-MM")
    private String closingMonth;

    @NotNull(message = "Loại giao dịch là bắt buộc")
    private TransactionType type;

    @NotNull(message = "Số tiền là bắt buộc")
    @Positive(message = "Số tiền phải > 0")
    private Long amount;

    private UUID accountFrom;

    private UUID accountTo;

    private OwnerType ownerType;

    private UUID fundId;

    private UUID liabilityId;

    private TransactionSource source;

    private UUID recurringItemId;

    private String note;

    /** Khóa chống ghi trùng do client sinh (mỗi lần mở form). */
    private String requestId;

    /** Phiên bản client đang sửa; lệch với DB thì trả TX_VERSION_CONFLICT. */
    private Integer expectedVersion;
}
