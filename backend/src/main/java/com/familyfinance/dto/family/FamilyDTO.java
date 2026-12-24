package com.familyfinance.dto.family;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

/** 010 contracts §C.2. pendingInvitationCount chỉ có khi người gọi là Quản trị. */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FamilyDTO {
    private UUID id;
    private String name;
    private Instant createdAt;
    private long memberCount;
    private String myRole;
    private Integer pendingInvitationCount;
}
