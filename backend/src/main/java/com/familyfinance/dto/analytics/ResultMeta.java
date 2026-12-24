package com.familyfinance.dto.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Thông tin kèm kết quả: khoảng thời gian, bộ lọc không còn tồn tại... */
@Data
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class ResultMeta {
    /** Các tháng trong khoảng đã chốt sổ. */
    private List<String> closedMonths = new ArrayList<>();
    /** Id trong bộ lọc không còn tồn tại / không thuộc gia đình (đã bị bỏ qua). */
    private List<java.util.UUID> missingFilterIds = new ArrayList<>();
    /** true khi có tháng chưa chốt (số dư suy ra từ sổ cái). */
    private boolean derived;
}
