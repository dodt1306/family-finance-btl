package com.familyfinance.dto.gmail;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** Chi tiết một lượt kèm các email đã xử lý. */
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class SyncRunDetailDTO extends SyncRunDTO {
    /** Số email đã nhập / đã bỏ qua từ trước, không xử lý lại trong lượt này. */
    private int previouslyKnownCount;
    private List<SyncRunItemDTO> items = new ArrayList<>();
}
