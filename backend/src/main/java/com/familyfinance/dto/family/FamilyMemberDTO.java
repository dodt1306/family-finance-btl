package com.familyfinance.dto.family;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.time.Instant;
import java.util.UUID;

/** 010 contracts §C.3: thành viên gia đình. JSON giữ tên trường "isMe". */
@Data
public class FamilyMemberDTO {
    private UUID userId;
    private String username;
    private String displayName;
    private String email;
    private String role;
    private Instant joinedAt;

    @JsonProperty("isMe")
    private boolean me;
}
