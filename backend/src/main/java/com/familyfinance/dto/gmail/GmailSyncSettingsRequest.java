package com.familyfinance.dto.gmail;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Set;

/** Lưu thiết lập đồng bộ (009 data-model §10). */
@Data
public class GmailSyncSettingsRequest {

    static final Set<Integer> INTERVALS = Set.of(15, 30, 60, 360);
    static final Set<Integer> LOOKBACKS = Set.of(7, 30, 90);

    @NotNull(message = "Thiếu bật/tắt tự động đồng bộ")
    private Boolean autoSyncEnabled;

    @NotNull(message = "Thiếu chu kỳ")
    private Integer intervalMinutes;

    @NotNull(message = "Thiếu phạm vi lần đầu")
    private Integer initialLookbackDays;

    /** Chu kỳ đồng bộ phải nằm trong các giá trị cho phép. */
    @JsonIgnore
    @AssertTrue(message = "Chu kỳ chỉ được là 15, 30, 60 hoặc 360 phút")
    public boolean isIntervalValid() {
        return intervalMinutes == null || INTERVALS.contains(intervalMinutes);
    }

    /** Số ngày đọc lại phải nằm trong các giá trị cho phép. */
    @JsonIgnore
    @AssertTrue(message = "Phạm vi lần đầu chỉ được là 7, 30 hoặc 90 ngày")
    public boolean isLookbackValid() {
        return initialLookbackDays == null || LOOKBACKS.contains(initialLookbackDays);
    }
}
