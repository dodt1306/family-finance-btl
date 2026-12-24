package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.enumtype.PeriodStatus;
import com.familyfinance.dto.MonthSummaryDTO;
import com.familyfinance.repository.AccountingPeriodRepo;
import com.familyfinance.repository.LedgerEntryRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Nguồn duy nhất cho số liệu tiền vào / tiền ra của tháng, thay cho các công thức
 * income - expense - transfer rải rác trước đây (research R2).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MonthSummaryService {

    private static final Pattern MONTH = Pattern.compile("^[0-9]{4}-(0[1-9]|1[0-2])$");

    private final LedgerEntryRepo ledgerEntryRepo;
    private final AccountingPeriodRepo accountingPeriodRepo;
    private final FamilyContext familyContext;

    /** Số tổng hợp của tháng tính từ sổ cái. */
    public MonthSummaryDTO summary(UUID familyId, String month) {
        requireValidMonth(month);
        List<Object[]> rows = ledgerEntryRepo.monthSummary(familyId, month);
        Object[] r = rows.isEmpty() ? new Object[7] : rows.get(0);
        return new MonthSummaryDTO(
                num(r[0]), num(r[1]), num(r[2]), num(r[3]), num(r[4]), num(r[5]), num(r[6]),
                periodStatus(familyId, month));
    }

    /**
     * CLOSED khi tháng đã khóa: sớm hơn hoặc bằng tháng chốt muộn nhất, kể cả tháng chưa từng có
     * hàng accounting_periods (spec FR-016). Chỉ đọc.
     */
    public String periodStatus(UUID familyId, String month) {
        String status = accountingPeriodRepo.periodStatus(familyId, month);
        return status != null ? status : PeriodStatus.OPEN.name();
    }

    /** Tháng phải đúng dạng YYYY-MM. */
    public void requireValidMonth(String month) {
        if (month == null || !MONTH.matcher(month).matches()) {
            throw new BusinessException("MONTH_INVALID", "Tháng không hợp lệ: " + month);
        }
    }

    /**
     * familyId truyền từ query (giữ cho tương thích frontend) phải khớp family của người đăng nhập.
     * Trả về family hiện tại.
     */
    public UUID requireCurrentFamily(UUID requestedFamilyId) {
        UUID current = familyContext.getCurrentFamilyId();
        if (requestedFamilyId != null && !requestedFamilyId.equals(current)) {
            throw new BusinessException("TX_FAMILY_MISMATCH", "Không có quyền xem dữ liệu của gia đình khác");
        }
        return current;
    }

    /** Đọc số từ kết quả truy vấn, null tính là 0. */
    private static long num(Object o) {
        return o == null ? 0L : ((Number) o).longValue();
    }
}
