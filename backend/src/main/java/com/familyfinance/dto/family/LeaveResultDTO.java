package com.familyfinance.dto.family;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 010 contracts §C.4: kết quả rời gia đình; familyDissolved = gia đình trống đã bị xóa (FR-032). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LeaveResultDTO {
    private boolean familyDissolved;
}
