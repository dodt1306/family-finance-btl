package com.familyfinance.service;

import com.familyfinance.dto.LiabilityReconciliationDTO;
import com.familyfinance.dto.ReconciliationDTO;
import com.familyfinance.mapper.ReconciliationMapper;
import com.familyfinance.repository.LedgerEntryRepo;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Báo cáo đối soát số dư (US5 AS3, FR-021): chỉ đọc, chỉ gia đình hiện tại. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LedgerReconciliationService {

    private final LedgerEntryRepo ledgerEntryRepo;
    private final LiabilityRepo liabilityRepo;
    private final ReconciliationMapper mapper;
    private final FamilyContext familyContext;

    /** So số dư lưu tạm với số dư tính từ sổ cái của từng tài khoản. */
    public List<ReconciliationDTO> reconcile() {
        return mapper.toDtos(ledgerEntryRepo.reconciliation(familyContext.getCurrentFamilyId()));
    }

    /** Đối soát khoản nợ của gia đình hiện tại (spec 003 FR-015). */
    public List<LiabilityReconciliationDTO> reconcileLiabilities() {
        return liabilityRepo.reconciliation(familyContext.getCurrentFamilyId()).stream()
                .map(r -> new LiabilityReconciliationDTO(
                        (UUID) r[0], (String) r[1], num(r[2]), num(r[3]), num(r[4])))
                .toList();
    }

    /** Đọc số từ kết quả truy vấn, giữ nguyên null. */
    private static Long num(Object o) {
        return o == null ? null : ((Number) o).longValue();
    }
}
