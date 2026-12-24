package com.familyfinance.service.loan;

import java.time.LocalDate;
import java.util.List;

/**
 * Đầu vào tính lịch.
 * <ul>
 *   <li>trackingStartBalance: dư nợ khi bắt đầu theo dõi (khoản vay mới: = loanAmount).</li>
 *   <li>trackingStartDueDate: kỳ đã trả gần nhất khi khai báo; null với khoản vay mới.</li>
 *   <li>changes: thay đổi lãi suất / gốc mỗi kỳ, sắp theo ngày hiệu lực rồi thời điểm tạo.</li>
 *   <li>balanceEvents: trả trước gốc / điều chỉnh dư nợ theo ngày (không gồm gốc trả theo kỳ).</li>
 * </ul>
 */
public record LoanScheduleInput(
        long loanAmount,
        LocalDate loanDate,
        LocalDate maturityDate,
        int paymentDay,
        long trackingStartBalance,
        LocalDate trackingStartDueDate,
        List<TermChange> changes,
        List<PrincipalPayment> balanceEvents,
        LocalDate today
) {
}
