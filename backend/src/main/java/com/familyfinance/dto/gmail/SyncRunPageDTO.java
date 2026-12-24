package com.familyfinance.dto.gmail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Một trang lịch sử đồng bộ. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SyncRunPageDTO {
    private List<SyncRunDTO> items;
    private int page;
    private int size;
    private boolean hasMore;
}
