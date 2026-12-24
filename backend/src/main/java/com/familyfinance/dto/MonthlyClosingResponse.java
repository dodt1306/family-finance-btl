package com.familyfinance.dto;

import com.familyfinance.domain.entity.MonthlyClosing;
import lombok.Data;

/** Kết quả chốt sổ theo định dạng cũ; hiện không nơi nào dùng, thay bằng ClosingDTO. */
@Data
public class MonthlyClosingResponse {

    private String month;
    private Long result;
    private Long carryOver;

    /** Dựng từ entity bản chốt. */
    public MonthlyClosingResponse(MonthlyClosing mc) {
        this.month = mc.getMonth();
     //   this.result = mc.getResultAmount();
        this.carryOver = mc.getCarryOverToNext();
    }
}
