package com.familyfinance.dto;

import com.familyfinance.domain.enumtype.FundType;
import lombok.Data;

import java.util.UUID;

/** Yêu cầu tạo quỹ theo cách cũ; hiện không nơi nào dùng, thay bằng FundUpsertRequest. */
@Data
public class FundCreateRequest {
    private UUID familyId;
    private String name;
    private FundType type;
}
