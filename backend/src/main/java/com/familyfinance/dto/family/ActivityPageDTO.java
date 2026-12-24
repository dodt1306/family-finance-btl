package com.familyfinance.dto.family;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 010 contracts §C.6: một trang nhật ký; nextBefore = null khi hết. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ActivityPageDTO {
    private List<FamilyActivityDTO> items;
    private Long nextBefore;
}
