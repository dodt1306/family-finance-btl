package com.familyfinance.dto.family;

import com.familyfinance.dto.gmail.UserRefDTO;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

/** 010 contracts §C.5: lời mời của gia đình (Quản trị xem / sao chép lại). */
@Data
public class InvitationDTO {
    private UUID id;
    private String code;
    private String role;
    private String note;
    private String status;
    private Instant createdAt;
    private Instant expiresAt;
    private UserRefDTO createdBy;
}
