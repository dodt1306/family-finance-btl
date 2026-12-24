package com.familyfinance.domain.entity;

import com.familyfinance.domain.enumtype.CreditorType;
import com.familyfinance.domain.enumtype.LiabilityStatus;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

/** Khoản nợ của gia đình (bảng liabilities). Số gốc và số còn lại tính từ sổ cái và biến động nợ. */
@Entity
@Table(name = "liabilities")
@Data
public class Liability {

    @Id
    @GeneratedValue
    private UUID id;

    private UUID familyId;

    private String name;

    @Enumerated(EnumType.STRING)
    private CreditorType creditorType; // BANK | PARENTS | PERSON

    /*
     * principalAmount, remainingAmount, status là cache của giá trị tính từ sổ cái + biến động nợ
     * (spec 003 FR-004). Chỉ fn_refresh_liability trong DB được ghi; JPA không bao giờ cập nhật.
     */
    @Column(updatable = false)
    private Long principalAmount;

    @Column(updatable = false)
    private Long remainingAmount;

    private LocalDate startDate;

    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private LiabilityStatus status; // ACTIVE | PAID_OFF

    private String note;

    /**
     * 007: phiên bản cho sửa thông tin chung. Không dùng @Version: khoản nợ không bao giờ lưu qua JPA
     * (SingleWritePathTest); chỉ liabilityRepo.updateInfo tăng giá trị này.
     */
    @Column(insertable = false, updatable = false)
    private Integer version;
}
