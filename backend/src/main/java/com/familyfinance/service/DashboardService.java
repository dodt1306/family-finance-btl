package com.familyfinance.service;

import com.familyfinance.domain.entity.Fund;
import com.familyfinance.dto.DashboardResponse;
import com.familyfinance.dto.MonthSummaryDTO;
import com.familyfinance.repository.FundRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Tổng hợp số liệu tháng cho trang Dashboard. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

    private final MonthSummaryService monthSummaryService;
    private final FundRepo fundRepo;

    /** Lấy số tổng hợp của tháng và các quỹ của gia đình. */
    public DashboardResponse getDashboard(UUID requestedFamilyId, String month) {

        UUID familyId = monthSummaryService.requireCurrentFamily(requestedFamilyId);
        MonthSummaryDTO s = monthSummaryService.summary(familyId, month);

        // Trước đây findAll() trả quỹ của mọi gia đình.
        List<Fund> funds = fundRepo.findByFamilyId(familyId);

        return new DashboardResponse(
                s.income(),
                s.expense(),
                s.allocation(),
                s.carryIn(),
                s.spendable(),
                funds
        );
    }
}
