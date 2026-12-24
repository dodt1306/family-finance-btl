package com.familyfinance.service.savings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 007 (research R9, FR-019): ngày đáo hạn, lãi dự kiến và trạng thái của sổ tiết kiệm. Lớp thuần, không
 * phụ thuộc Spring; lãi dự kiến chỉ để tham khảo, không bao giờ tự ghi vào sổ cái.
 *
 * <p>lãi dự kiến = round_half_up(số dư × lãi suất%/100 × số ngày thực tế / 365).
 */
public final class SavingsCalculator {

    /** Số ngày trước đáo hạn để gắn nhãn "Sắp đáo hạn". */
    public static final int DUE_SOON_DAYS = 30;

    /** Tình trạng sổ: thiếu thông tin, đang gửi, sắp đáo hạn, đã đáo hạn. */
    public enum Status { NONE, ACTIVE, DUE_SOON, MATURED }

    /** Ngày đáo hạn, số ngày gửi, lãi dự kiến và tình trạng. */
    public record Result(LocalDate maturityDate, Long days, Long expectedInterest, Status status,
                         Long daysToMaturity) {
    }

    /** Lớp tiện ích chỉ có hàm tĩnh, không cho tạo đối tượng. */
    private SavingsCalculator() {
    }

    /** Tính lãi dự kiến và ngày đáo hạn của sổ tiết kiệm. */
    public static Result compute(long balance, LocalDate depositDate, Integer termMonths, BigDecimal annualRate,
                                 LocalDate today) {
        if (depositDate == null || termMonths == null || termMonths <= 0 || annualRate == null) {
            return new Result(null, null, null, Status.NONE, null);
        }
        LocalDate maturity = depositDate.plusMonths(termMonths);
        long days = ChronoUnit.DAYS.between(depositDate, maturity);
        long interest = BigDecimal.valueOf(Math.max(0, balance))
                .multiply(annualRate)
                .multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(100L * 365L), 0, RoundingMode.HALF_UP)
                .longValueExact();
        long toMaturity = ChronoUnit.DAYS.between(today, maturity);
        Status status = toMaturity <= 0 ? Status.MATURED
                : toMaturity <= DUE_SOON_DAYS ? Status.DUE_SOON
                : Status.ACTIVE;
        return new Result(maturity, days, interest, status, toMaturity);
    }
}
