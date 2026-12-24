package com.familyfinance.dto.gmail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Số đơn hàng đã nhập từ một hộp thư. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrdersImportedDTO {
    private long total;
    private long last30Days;
}
