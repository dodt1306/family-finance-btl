package com.familyfinance.dto.family;

import com.familyfinance.dto.gmail.UserRefDTO;
import lombok.Data;

import java.time.Instant;
import java.util.Map;

/** 010 contracts §C.6: một mục nhật ký gia đình. actor = null nghĩa là "Hệ thống". */
@Data
public class FamilyActivityDTO {
    private Long id;
    private String type;
    private UserRefDTO actor;
    private UserRefDTO target;
    private Map<String, Object> details;
    private Instant occurredAt;
}
