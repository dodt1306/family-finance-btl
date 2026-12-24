package com.familyfinance.dto.gmail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Kết quả "Đồng bộ tất cả": lượt đã bắt đầu / nhập vào, và hộp thư bị bỏ qua (cần kết nối lại). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SyncAllResultDTO {
    private List<SyncRunDTO> runs;
    private List<SkippedLinkDTO> skipped;
}
