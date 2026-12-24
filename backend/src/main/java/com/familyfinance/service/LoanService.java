package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Liability;
import com.familyfinance.domain.entity.LiabilityMovement;
import com.familyfinance.domain.entity.LoanPayment;
import com.familyfinance.domain.entity.LoanTermChange;
import com.familyfinance.domain.entity.LoanTerms;
import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.InstallmentStatus;
import com.familyfinance.domain.enumtype.LiabilityMovementKind;
import com.familyfinance.domain.enumtype.LoanPaymentComponent;
import com.familyfinance.domain.enumtype.LoanTermChangeKind;
import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.PrepayMode;
import com.familyfinance.domain.enumtype.TermChangeSource;
import com.familyfinance.domain.enumtype.TransactionStatus;
import com.familyfinance.dto.AttachLoanTermsRequest;
import com.familyfinance.dto.CreateLoanRequest;
import com.familyfinance.dto.DebtOverviewDTO;
import com.familyfinance.dto.DebtOverviewItemDTO;
import com.familyfinance.dto.InstallmentDTO;
import com.familyfinance.dto.InstallmentPrincipalRequest;
import com.familyfinance.dto.LoanDetailDTO;
import com.familyfinance.dto.LoanPaymentRequest;
import com.familyfinance.dto.LoanPaymentResultDTO;
import com.familyfinance.dto.LoanTermsDTO;
import com.familyfinance.dto.PaymentSuggestionDTO;
import com.familyfinance.dto.PrepaymentRequest;
import com.familyfinance.dto.RateChangeRequest;
import com.familyfinance.dto.UpcomingInstallmentDTO;
import com.familyfinance.dto.ReconcileRequest;
import com.familyfinance.dto.ReconcileResultDTO;
import com.familyfinance.dto.TermChangeDTO;
import com.familyfinance.mapper.LoanMapper;
import com.familyfinance.repository.LiabilityMovementRepo;
import com.familyfinance.repository.LiabilityRepo;
import com.familyfinance.repository.LoanPaymentRepo;
import com.familyfinance.repository.LoanTermChangeRepo;
import com.familyfinance.repository.LoanTermsRepo;
import com.familyfinance.repository.TransactionRepo;
import com.familyfinance.repository.UserRepo;
import com.familyfinance.security.FamilyContext;
import com.familyfinance.service.loan.Installment;
import com.familyfinance.service.loan.LoanPaymentCommand;
import com.familyfinance.service.loan.LoanPaymentGroup;
import com.familyfinance.service.loan.LoanSchedule;
import com.familyfinance.service.loan.LoanScheduleCalculator;
import com.familyfinance.service.loan.LoanScheduleInput;
import com.familyfinance.service.loan.PrincipalPayment;
import com.familyfinance.service.loan.TermChange;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Khoản vay có lịch trả (spec 004): CHỈ điều phối và tính toán.
 * <ul>
 *   <li>Lịch trả tính bằng {@link LoanScheduleCalculator} từ điều khoản, thay đổi điều khoản, trả trước và
 *       điều chỉnh dư nợ; trạng thái kỳ tính từ loan_payments + giao dịch ACTIVE (research R5).</li>
 *   <li>Mọi ghi tiền / dư nợ đi qua {@link TransactionService} (003 FR-001). Điều khoản ghi qua
 *       sp_create_loan_terms / sp_record_loan_term_change.</li>
 *   <li>Mọi hàm kiểm tra khoản nợ thuộc gia đình đăng nhập.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class LoanService {

    /** 007: khu "Sắp đến hạn" lấy kỳ đến hạn trong số ngày này. */
    private static final int UPCOMING_DAYS = 30;

    private static final Set<InstallmentStatus> SETTLED =
            EnumSet.of(InstallmentStatus.PAID, InstallmentStatus.PAID_LATE, InstallmentStatus.PAID_BEFORE_TRACKING);

    private final LoanTermsRepo loanTermsRepo;
    private final LoanTermChangeRepo termChangeRepo;
    private final LoanPaymentRepo loanPaymentRepo;
    private final LiabilityRepo liabilityRepo;
    private final LiabilityMovementRepo movementRepo;
    private final TransactionRepo transactionRepo;
    private final UserRepo userRepo;
    private final LiabilityService liabilityService;
    private final TransactionService transactionService;
    private final LoanMapper loanMapper;
    private final FamilyContext familyContext;

    /* ======================= US1: khai báo, lịch trả ======================= */

    /** Tạo khoản vay ngân hàng: khoản nợ kèm điều khoản và lịch trả. */
    @Transactional
    public LoanDetailDTO createLoan(CreateLoanRequest req) {
        int n = LoanScheduleCalculator.installmentCount(req.getLoanDate(), req.getMaturityDate());
        long installmentPrincipal = req.getInstallmentPrincipal() != null ? req.getInstallmentPrincipal()
                : LoanScheduleCalculator.defaultInstallmentPrincipal(req.getLoanAmount(), n);
        long balance = req.getCurrentBalance() != null ? req.getCurrentBalance() : req.getLoanAmount();

        UUID id = UUID.randomUUID();
        String creditor = req.getCreditorType() != null && !req.getCreditorType().isBlank()
                ? req.getCreditorType() : "BANK";
        transactionService.createLiability(id, req.getName().trim(), creditor, balance, req.getLoanDate(),
                "Hợp đồng " + req.getContractNo().trim());
        loanTermsRepo.create(familyContext.getCurrentFamilyId(), id, req.getContractNo(), req.getLender(),
                req.getLoanAmount(), req.getLoanDate(), req.getMaturityDate(), req.getPaymentDay(),
                req.getAnnualRate(), installmentPrincipal, balance, req.getLastPaidDueDate(),
                familyContext.getCurrentUserId());
        return schedule(id, LocalDate.now());
    }

    /**
     * Bổ sung điều khoản cho khoản nợ có sẵn (FR-004). Dư nợ khai báo khác số còn lại: phải xác nhận kèm
     * lý do, rồi ghi biến động MANUAL_ADJUST = chênh lệch (research R7).
     */
    @Transactional
    public LoanDetailDTO attachTerms(UUID liabilityId, AttachLoanTermsRequest req) {
        liabilityService.requireOwnLiability(liabilityId);
        if (loanTermsRepo.existsById(liabilityId)) {
            throw new BusinessException("LOAN_TERMS_EXISTS", "Khoản nợ đã có thông tin khoản vay");
        }
        long system = remaining(liabilityId);
        long declared = req.getCurrentBalance() != null ? req.getCurrentBalance() : system;
        long diff = declared - system;
        if (diff != 0) {
            requireConfirmation(req.getConfirmAdjustment(), req.getReason(), system, declared);
            transactionService.recordLiabilityMovement(liabilityId, LiabilityMovementKind.MANUAL_ADJUST, diff,
                    YearMonth.now().toString(), null, null, req.getReason().trim());
        }
        int n = LoanScheduleCalculator.installmentCount(req.getLoanDate(), req.getMaturityDate());
        long installmentPrincipal = req.getInstallmentPrincipal() != null ? req.getInstallmentPrincipal()
                : LoanScheduleCalculator.defaultInstallmentPrincipal(req.getLoanAmount(), n);
        loanTermsRepo.create(familyContext.getCurrentFamilyId(), liabilityId, req.getContractNo(), req.getLender(),
                req.getLoanAmount(), req.getLoanDate(), req.getMaturityDate(), req.getPaymentDay(),
                req.getAnnualRate(), installmentPrincipal, declared, req.getLastPaidDueDate(),
                familyContext.getCurrentUserId());
        return schedule(liabilityId, LocalDate.now());
    }

    /** Điều khoản, lịch trả từng kỳ và tình trạng đã trả của khoản vay. */
    @Transactional(readOnly = true)
    public LoanDetailDTO schedule(UUID liabilityId, LocalDate today) {
        Liability liability = liabilityService.requireOwnLiability(liabilityId);
        LoanView v = load(requireTerms(liabilityId), today);

        LoanDetailDTO dto = new LoanDetailDTO();
        dto.setLiabilityId(liabilityId);
        dto.setName(liability.getName());
        dto.setCreditorType(liability.getCreditorType() != null ? liability.getCreditorType().name() : null);
        dto.setTerms(v.termsDto());
        dto.setRemaining(remaining(liabilityId));
        dto.setAccruedInterest(v.schedule().accruedInterest());
        dto.setAccruedDays(v.schedule().accruedDays());
        dto.setInterestPaidTotal(nz(loanPaymentRepo.interestTotal(liabilityId)));
        dto.setInstallments(v.installments());
        dto.setRemainingInstallments((int) v.installments().stream()
                .filter(i -> !SETTLED.contains(InstallmentStatus.valueOf(i.getStatus()))).count());
        dto.setTermChanges(termChangeDtos(v.changes()));
        return dto;
    }

    /* ======================= US2: gợi ý, trả kỳ ======================= */

    /** Gợi ý cho kỳ chưa trả sớm nhất (FR-009); kỳ trả thiếu thì gợi ý phần còn thiếu. */
    @Transactional(readOnly = true)
    public PaymentSuggestionDTO suggestion(UUID liabilityId, LocalDate date) {
        liabilityService.requireOwnLiability(liabilityId);
        LoanTerms terms = requireTerms(liabilityId);
        LoanView v = load(terms, date);

        PaymentSuggestionDTO s = new PaymentSuggestionDTO();
        s.setPaymentDate(date);
        s.setClosingMonth(YearMonth.from(date).toString());
        s.setContractNo(terms.getContractNo());
        YearMonth month = YearMonth.from(date);
        s.setCurrentMonthAlreadyPaid(v.installments().stream().anyMatch(i ->
                YearMonth.from(i.getDueDate()).equals(month) && SETTLED.contains(InstallmentStatus.valueOf(i.getStatus()))));

        v.installments().stream()
                .filter(i -> !SETTLED.contains(InstallmentStatus.valueOf(i.getStatus())))
                .findFirst()
                .ifPresent(i -> {
                    s.setInstallmentNo(i.getInstallmentNo());
                    s.setDueDate(i.getDueDate());
                    s.setPrincipal(Math.max(0, i.getPrincipal() - i.getPaidPrincipal()));
                    s.setInterest(Math.max(0, i.getInterest() - i.getPaidInterest()));
                    s.setTotal(s.getPrincipal() + s.getInterest());
                    s.setPartial(InstallmentStatus.PARTIAL.name().equals(i.getStatus()));
                    s.setStatus(i.getStatus());
                    s.setOverdueDays(i.getOverdueDays());
                });
        return s;
    }

    /** Trả một kỳ vay, tách gốc và lãi thành hai giao dịch; gửi lại cùng requestId không ghi thêm. */
    @Transactional
    public LoanPaymentResultDTO pay(UUID liabilityId, LoanPaymentRequest req) {
        liabilityService.requireOwnLiability(liabilityId);
        LoanTerms terms = requireTerms(liabilityId);
        UUID familyId = familyContext.getCurrentFamilyId();
        String rid = blankToNull(req.getRequestId());
        boolean resend = rid != null && (transactionService.alreadyRecorded(familyId, rid + ":P")
                || transactionService.alreadyRecorded(familyId, rid + ":I"));
        if (!resend) {
            InstallmentDTO inst = installment(load(terms, req.getDate()), req.getInstallmentNo());
            if (SETTLED.contains(InstallmentStatus.valueOf(inst.getStatus()))) {
                throw new BusinessException("INSTALLMENT_INVALID",
                        "Kỳ " + req.getInstallmentNo() + " đã trả đủ");
            }
            requirePositiveTotal(req);
        }
        LoanPaymentGroup g = transactionService.recordLoanPayment(command(liabilityId, terms, req));
        return result(g);
    }

    /** Sửa một lần trả nợ vay đã ghi. */
    @Transactional
    public LoanPaymentResultDTO updatePayment(UUID liabilityId, LoanPaymentRequest req) {
        liabilityService.requireOwnLiability(liabilityId);
        LoanTerms terms = requireTerms(liabilityId);
        if (req.getPaymentGroup() == null) {
            throw new BusinessException("VALIDATION_ERROR", "paymentGroup: Thiếu khoản trả nợ vay cần sửa");
        }
        installment(load(terms, req.getDate()), req.getInstallmentNo());
        requirePositiveTotal(req);
        LoanPaymentGroup g = transactionService.updateLoanPayment(req.getPaymentGroup(),
                command(liabilityId, terms, req), req.getExpectedPrincipalVersion(), req.getExpectedInterestVersion());
        return result(g);
    }

    /* ======================= US3: màn hình tổng hợp ======================= */

    /** Tổng quan mọi khoản nợ: còn lại, kỳ tới, quá hạn. */
    @Transactional(readOnly = true)
    public DebtOverviewDTO overview(LocalDate today) {
        UUID familyId = familyContext.getCurrentFamilyId();
        List<Liability> liabilities = liabilityRepo.findByFamilyId(familyId);
        Map<UUID, LoanTerms> termsById = loanTermsRepo.findByFamilyId(familyId).stream()
                .collect(Collectors.toMap(LoanTerms::getLiabilityId, Function.identity()));
        Map<UUID, long[]> derivedById = new HashMap<>();
        if (!liabilities.isEmpty()) {
            for (Object[] row : liabilityRepo.derivedAmounts(liabilities.stream().map(Liability::getId).toList())) {
                derivedById.put((UUID) row[0], new long[]{((Number) row[1]).longValue(), ((Number) row[2]).longValue()});
            }
        }

        YearMonth month = YearMonth.from(today);
        LocalDate horizon = today.plusDays(UPCOMING_DAYS);
        List<DebtOverviewItemDTO> items = new ArrayList<>();
        List<UpcomingInstallmentDTO> upcoming = new ArrayList<>();
        long totalRemaining = 0;
        long totalDue = 0;
        long interestTotal = 0;
        long paidThisMonth = 0;
        int overdueCount = 0;
        for (Liability l : liabilities) {
            long[] d = derivedById.getOrDefault(l.getId(), new long[]{0, 0});
            long principalTotal = d[0];
            long rem = d[1];
            DebtOverviewItemDTO item = new DebtOverviewItemDTO();
            item.setLiabilityId(l.getId());
            item.setName(l.getName());
            item.setCreditorType(l.getCreditorType() != null ? l.getCreditorType().name() : null);
            item.setRemaining(rem);
            item.setStatus(LiabilityStatusRule.of(principalTotal, rem));
            item.setPrincipalTotal(principalTotal);
            item.setPaidPrincipal(Math.max(0, principalTotal - rem));
            item.setProgressPct(principalTotal > 0 ? (double) (principalTotal - rem) / principalTotal : null);
            item.setDueDate(l.getEndDate());
            item.setVersion(l.getVersion());
            item.setNote(l.getNote());
            int overdueDays = 0;
            LoanTerms terms = termsById.get(l.getId());
            if (terms != null) {
                item.setHasLoanTerms(true);
                item.setContractNo(terms.getContractNo());
                item.setLender(terms.getLender());
                item.setInterestPaidTotal(nz(loanPaymentRepo.interestTotal(l.getId())));
                LoanView v = load(terms, today);
                List<InstallmentDTO> installments = v.installments();
                InstallmentDTO current = currentInstallment(installments, today, month);
                item.setCurrentInstallment(current);
                if (current != null && !SETTLED.contains(InstallmentStatus.valueOf(current.getStatus()))) {
                    item.setDueAmount(Math.max(0, current.getTotal() - current.getPaidPrincipal() - current.getPaidInterest()));
                }
                item.setCurrentRate(v.termsDto() != null ? v.termsDto().getCurrentRate() : null);
                int remainingCount = 0;
                for (InstallmentDTO i : installments) {
                    InstallmentStatus st = InstallmentStatus.valueOf(i.getStatus());
                    if (YearMonth.from(i.getDueDate()).equals(month)) {
                        paidThisMonth += i.getPaidPrincipal() + i.getPaidInterest();
                    }
                    if (SETTLED.contains(st) || rem == 0) {
                        continue;
                    }
                    remainingCount++;
                    if (item.getNextDueDate() == null) {
                        item.setNextDueDate(i.getDueDate());
                    }
                    overdueDays = Math.max(overdueDays, i.getOverdueDays());
                    if (i.getOverdueDays() > 0) {
                        overdueCount++;   // FR-021: đếm theo kỳ quá hạn
                    }
                    // Số của từng kỳ lấy thẳng từ lịch (cùng nguồn với suggestion()), KHÔNG gọi suggestion()
                    // cho từng kỳ: hàm đó luôn trả kỳ chưa trả sớm nhất.
                    if (!i.getDueDate().isAfter(horizon)) {
                        UpcomingInstallmentDTO u = new UpcomingInstallmentDTO();
                        u.setLiabilityId(l.getId());
                        u.setName(l.getName());
                        u.setInstallmentNo(i.getInstallmentNo());
                        u.setDueDate(i.getDueDate());
                        u.setPrincipal(Math.max(0, i.getPrincipal() - i.getPaidPrincipal()));
                        u.setInterest(Math.max(0, i.getInterest() - i.getPaidInterest()));
                        u.setTotal(u.getPrincipal() + u.getInterest());
                        u.setOverdueDays(i.getOverdueDays());
                        u.setHasLoanTerms(true);
                        upcoming.add(u);
                    }
                }
                item.setRemainingInstallments(remainingCount);
                interestTotal += item.getInterestPaidTotal();
            } else {
                for (Object[] row : liabilityRepo.progress(l.getId(), month.toString(), month.toString())) {
                    paidThisMonth += ((Number) row[1]).longValue();
                }
                if (rem > 0 && l.getEndDate() != null) {
                    if (l.getEndDate().isBefore(today)) {
                        overdueDays = (int) java.time.temporal.ChronoUnit.DAYS.between(l.getEndDate(), today);
                        overdueCount++;   // khoản không lịch quá hẹn trả = một kỳ quá hạn
                    }
                    if (!l.getEndDate().isAfter(horizon)) {
                        UpcomingInstallmentDTO u = new UpcomingInstallmentDTO();
                        u.setLiabilityId(l.getId());
                        u.setName(l.getName());
                        u.setDueDate(l.getEndDate());
                        u.setPrincipal(rem);
                        u.setTotal(rem);
                        u.setOverdueDays(overdueDays);
                        upcoming.add(u);
                    }
                }
            }
            item.setOverdueDays(overdueDays);
            item.setDisplayStatus(LiabilityStatusRule.isPaidOff(principalTotal, rem) ? "PAID_OFF"
                    : overdueDays > 0 ? "OVERDUE" : "ACTIVE");
            totalRemaining += rem;
            totalDue += item.getDueAmount();
            items.add(item);
        }
        upcoming.sort(java.util.Comparator
                .comparing((UpcomingInstallmentDTO u) -> u.getOverdueDays() > 0 ? 0 : 1)
                .thenComparing(UpcomingInstallmentDTO::getDueDate));

        DebtOverviewDTO dto = new DebtOverviewDTO();
        dto.setMonth(month.toString());
        dto.setTotalRemaining(totalRemaining);
        dto.setTotalDueThisMonth(totalDue);
        dto.setItems(items);
        dto.setInterestPaidTotal(interestTotal);
        dto.setPaidThisMonth(paidThisMonth);
        dto.setOverdueCount(overdueCount);
        dto.setUpcoming(upcoming);
        return dto;
    }

    /** Kỳ quá hạn / trả thiếu sớm nhất (hạn trước hôm nay), nếu không có thì kỳ đến hạn trong tháng. */
    private static InstallmentDTO currentInstallment(List<InstallmentDTO> installments, LocalDate today, YearMonth month) {
        for (InstallmentDTO i : installments) {
            InstallmentStatus st = InstallmentStatus.valueOf(i.getStatus());
            if (st == InstallmentStatus.OVERDUE
                    || (st == InstallmentStatus.PARTIAL && i.getDueDate().isBefore(today))) {
                return i;
            }
        }
        // Kỳ đã trả trước khi bắt đầu theo dõi không phải "kỳ tháng này" (số liệu chỉ là lý thuyết).
        return installments.stream()
                .filter(i -> YearMonth.from(i.getDueDate()).equals(month)
                        && !InstallmentStatus.PAID_BEFORE_TRACKING.name().equals(i.getStatus()))
                .findFirst().orElse(null);
    }

    /* ======================= US4: đổi điều khoản, trả trước, đối chiếu ======================= */

    /** Ghi lãi suất mới từ ngày hiệu lực và trả về lịch đã tính lại. */
    @Transactional
    public LoanDetailDTO changeRate(UUID liabilityId, RateChangeRequest req) {
        liabilityService.requireOwnLiability(liabilityId);
        requireTerms(liabilityId);
        termChangeRepo.record(familyContext.getCurrentFamilyId(), liabilityId, LoanTermChangeKind.RATE.name(),
                req.getAnnualRate(), req.getEffectiveDate(), TermChangeSource.USER.name(), req.getReason(),
                familyContext.getCurrentUserId());
        return schedule(liabilityId, LocalDate.now());
    }

    /** Ghi số gốc mỗi kỳ mới từ ngày hiệu lực và trả về lịch đã tính lại. */
    @Transactional
    public LoanDetailDTO changeInstallmentPrincipal(UUID liabilityId, InstallmentPrincipalRequest req) {
        liabilityService.requireOwnLiability(liabilityId);
        requireTerms(liabilityId);
        termChangeRepo.record(familyContext.getCurrentFamilyId(), liabilityId,
                LoanTermChangeKind.INSTALLMENT_PRINCIPAL.name(), BigDecimal.valueOf(req.getInstallmentPrincipal()),
                req.getEffectiveDate(), TermChangeSource.USER.name(), req.getReason(),
                familyContext.getCurrentUserId());
        return schedule(liabilityId, LocalDate.now());
    }

    /**
     * Trả trước gốc (FR-013). REDUCE_INSTALLMENT: gốc mỗi kỳ mới = ceil(dư nợ sau trả / số kỳ còn lại đến
     * ngày đến hạn cuối / 1.000) × 1.000, ghi thay đổi nguồn PREPAYMENT (research R6).
     */
    @Transactional
    public LoanPaymentResultDTO prepay(UUID liabilityId, PrepaymentRequest req) {
        liabilityService.requireOwnLiability(liabilityId);
        LoanTerms terms = requireTerms(liabilityId);
        PrepayMode mode;
        try {
            mode = PrepayMode.valueOf(req.getMode());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("VALIDATION_ERROR", "mode: SHORTEN_TERM hoặc REDUCE_INSTALLMENT");
        }
        String month = req.getClosingMonth() != null ? req.getClosingMonth() : YearMonth.from(req.getDate()).toString();
        LoanPaymentCommand cmd = new LoanPaymentCommand(liabilityId, terms.getContractNo(), null, req.getAmount(), 0,
                req.getAccountFrom(), req.getFundId(), req.getDate(), month, ownerType(req.getOwnerType()),
                req.getNote(), req.getRequestId());
        LoanPaymentGroup g = transactionService.recordPrepayment(cmd, mode);

        if (g.created() && mode == PrepayMode.REDUCE_INSTALLMENT) {
            long after = remaining(liabilityId);
            int left = LoanScheduleCalculator.installmentsDueAfter(terms.getLoanDate(), terms.getMaturityDate(),
                    terms.getPaymentDay(), req.getDate());
            if (after > 0 && left > 0) {
                termChangeRepo.record(familyContext.getCurrentFamilyId(), liabilityId,
                        LoanTermChangeKind.INSTALLMENT_PRINCIPAL.name(),
                        BigDecimal.valueOf(LoanScheduleCalculator.defaultInstallmentPrincipal(after, left)),
                        req.getDate(), TermChangeSource.PREPAYMENT.name(),
                        "Trả trước " + req.getAmount() + ": giảm số trả mỗi kỳ", familyContext.getCurrentUserId());
            }
        }
        return result(g);
    }

    /** Đối chiếu dư nợ ngân hàng (FR-016): chưa xác nhận thì chỉ trả chênh lệch. */
    @Transactional
    public ReconcileResultDTO reconcile(UUID liabilityId, ReconcileRequest req) {
        liabilityService.requireOwnLiability(liabilityId);
        long system = remaining(liabilityId);
        long diff = req.getBankBalance() - system;
        if (diff == 0 || !Boolean.TRUE.equals(req.getConfirmAdjustment())) {
            return new ReconcileResultDTO(system, req.getBankBalance(), diff, false);
        }
        if (req.getReason() == null || req.getReason().isBlank()) {
            throw new BusinessException("REASON_REQUIRED", "Điều chỉnh dư nợ phải có lý do");
        }
        transactionService.recordLiabilityMovement(liabilityId, LiabilityMovementKind.MANUAL_ADJUST, diff,
                YearMonth.now().toString(), null, null, req.getReason().trim());
        return new ReconcileResultDTO(system, req.getBankBalance(), diff, true);
    }

    /* ======================= Tính lịch + trạng thái (research R2, R5) ======================= */

    /** Khoản vay đã nạp đủ: điều khoản, thay đổi, lịch và tình trạng các kỳ. */
    private record LoanView(LoanTerms terms, List<LoanTermChange> changes, LoanSchedule schedule,
                            List<InstallmentDTO> installments, LoanTermsDTO termsDto) {
    }

    /** Nạp điều khoản, thay đổi, các khoản đã trả rồi tính lịch. */
    private LoanView load(LoanTerms terms, LocalDate today) {
        UUID id = terms.getLiabilityId();
        List<LoanTermChange> changes = termChangeRepo.findByLiabilityIdOrderByEffectiveDateAscCreatedAtAsc(id);
        List<LoanPayment> payments = loanPaymentRepo.findByLiabilityId(id);
        Map<UUID, Transaction> txs = transactionRepo.findAllById(payments.stream().map(LoanPayment::getTransactionId).toList())
                .stream().filter(t -> t.getStatus() == TransactionStatus.ACTIVE)
                .collect(Collectors.toMap(Transaction::getId, Function.identity()));

        // Biến động dư nợ ngoài lịch: trả trước gốc + điều chỉnh tay sau khi khai báo khoản vay.
        List<PrincipalPayment> events = new ArrayList<>();
        for (LoanPayment p : payments) {
            Transaction t = txs.get(p.getTransactionId());
            if (t != null && p.getComponent() == LoanPaymentComponent.PREPAYMENT) {
                events.add(new PrincipalPayment(t.getDate(), t.getAmount()));
            }
        }
        for (LiabilityMovement m : movementRepo.findByLiabilityIdOrderByCreatedAtAsc(id)) {
            if (m.getKind() == LiabilityMovementKind.MANUAL_ADJUST && terms.getCreatedAt() != null
                    && m.getCreatedAt().isAfter(terms.getCreatedAt())) {
                events.add(new PrincipalPayment(
                        m.getCreatedAt().atZoneSameInstant(ZoneId.systemDefault()).toLocalDate(), -m.getAmount()));
            }
        }

        List<TermChange> termChanges = changes.stream()
                .map(c -> new TermChange(c.getKind(), c.getValue(), c.getEffectiveDate())).toList();
        LoanSchedule schedule = LoanScheduleCalculator.calculate(new LoanScheduleInput(
                terms.getLoanAmount(), terms.getLoanDate(), terms.getMaturityDate(), terms.getPaymentDay(),
                terms.getTrackingStartBalance(), terms.getTrackingStartDueDate(), termChanges, events, today));

        // Đã trả theo kỳ: chỉ giao dịch còn ACTIVE.
        Map<Integer, long[]> paid = new HashMap<>();
        Map<Integer, LocalDate> paidDate = new HashMap<>();
        for (LoanPayment p : payments) {
            Transaction t = txs.get(p.getTransactionId());
            if (t == null || p.getInstallmentNo() == null) {
                continue;
            }
            long[] a = paid.computeIfAbsent(p.getInstallmentNo(), k -> new long[2]);
            a[p.getComponent() == LoanPaymentComponent.INTEREST ? 1 : 0] += t.getAmount();
            paidDate.merge(p.getInstallmentNo(), t.getDate(), (x, y) -> x.isAfter(y) ? x : y);
        }

        List<InstallmentDTO> dtos = new ArrayList<>(schedule.installments().size());
        for (Installment inst : schedule.installments()) {
            InstallmentDTO d = loanMapper.toDto(inst);
            long[] a = paid.getOrDefault(inst.installmentNo(), new long[2]);
            d.setPaidPrincipal(a[0]);
            d.setPaidInterest(a[1]);
            d.setPaidDate(paidDate.get(inst.installmentNo()));
            d.setStatus(status(inst, a[0], a[1], d.getPaidDate(), today).name());
            if (InstallmentStatus.OVERDUE.name().equals(d.getStatus())
                    || InstallmentStatus.PARTIAL.name().equals(d.getStatus())) {
                d.setOverdueDays((int) Math.max(0, ChronoUnit.DAYS.between(inst.dueDate(), today)));
            }
            dtos.add(d);
        }

        LoanTermsDTO termsDto = loanMapper.toDto(terms);
        termsDto.setInstallmentCount(LoanScheduleCalculator.installmentCount(terms.getLoanDate(), terms.getMaturityDate()));
        termsDto.setCurrentRate(effective(changes, LoanTermChangeKind.RATE, today));
        BigDecimal principal = effective(changes, LoanTermChangeKind.INSTALLMENT_PRINCIPAL, today);
        termsDto.setCurrentInstallmentPrincipal(principal != null ? principal.longValue() : 0);
        return new LoanView(terms, changes, schedule, dtos, termsDto);
    }

    /** Trạng thái một kỳ theo số đã trả và ngày đến hạn. */
    private static InstallmentStatus status(Installment inst, long paidP, long paidI, LocalDate paidDate, LocalDate today) {
        if (inst.beforeTracking()) {
            return InstallmentStatus.PAID_BEFORE_TRACKING;
        }
        if (paidP + paidI > 0 && paidP >= inst.principal() && paidI >= inst.interest()) {
            return paidDate != null && paidDate.isAfter(inst.dueDate()) ? InstallmentStatus.PAID_LATE : InstallmentStatus.PAID;
        }
        if (paidP + paidI > 0) {
            return InstallmentStatus.PARTIAL;
        }
        if (today.isBefore(inst.dueDate())) {
            return InstallmentStatus.UPCOMING;
        }
        return today.isEqual(inst.dueDate()) ? InstallmentStatus.DUE : InstallmentStatus.OVERDUE;
    }

    /** Giá trị (lãi suất hoặc gốc mỗi kỳ) đang áp dụng tại một ngày. */
    private static BigDecimal effective(List<LoanTermChange> changes, LoanTermChangeKind kind, LocalDate date) {
        BigDecimal value = null;
        for (LoanTermChange c : changes) {
            if (c.getKind() == kind && (value == null || !c.getEffectiveDate().isAfter(date))) {
                value = c.getValue();
            }
        }
        return value;
    }

    /* ======================= Tiện ích ======================= */

    /** Điều khoản vay; không có thì báo LOAN_NOT_FOUND. */
    private LoanTerms requireTerms(UUID liabilityId) {
        return loanTermsRepo.findByLiabilityIdAndFamilyId(liabilityId, familyContext.getCurrentFamilyId())
                .orElseThrow(() -> new BusinessException("LOAN_NOT_FOUND", "Khoản nợ chưa có thông tin khoản vay"));
    }

    /** Một kỳ trong lịch; kỳ trước khi theo dõi không được chọn. */
    private static InstallmentDTO installment(LoanView v, Integer no) {
        return v.installments().stream()
                .filter(i -> no != null && i.getInstallmentNo() == no
                        && !InstallmentStatus.PAID_BEFORE_TRACKING.name().equals(i.getStatus()))
                .findFirst()
                .orElseThrow(() -> new BusinessException("INSTALLMENT_INVALID", "Kỳ trả nợ không tồn tại: " + no));
    }

    /** Số nợ còn lại tính từ sổ cái. */
    private long remaining(UUID liabilityId) {
        List<Object[]> rows = liabilityRepo.derivedAmounts(List.of(liabilityId));
        return rows.isEmpty() ? 0 : ((Number) rows.get(0)[2]).longValue();
    }

    /** Dư nợ khai báo khác hệ thống thì phải xác nhận kèm lý do. */
    private static void requireConfirmation(Boolean confirm, String reason, long system, long declared) {
        if (!Boolean.TRUE.equals(confirm) || reason == null || reason.isBlank()) {
            throw new BusinessException("ADJUSTMENT_CONFIRM_REQUIRED",
                    "Dư nợ khai báo " + declared + " khác dư nợ hệ thống " + system
                            + ": cần xác nhận điều chỉnh kèm lý do",
                    new ReconcileResultDTO(system, declared, declared - system, false));
        }
    }

    /** Tổng gốc và lãi phải lớn hơn 0. */
    private static void requirePositiveTotal(LoanPaymentRequest req) {
        if (nz(req.getPrincipal()) + nz(req.getInterest()) <= 0) {
            throw new BusinessException("VALIDATION_ERROR", "Số tiền trả phải lớn hơn 0");
        }
    }

    /** Đổi yêu cầu của giao diện thành lệnh ghi khoản trả. */
    private LoanPaymentCommand command(UUID liabilityId, LoanTerms terms, LoanPaymentRequest req) {
        String month = req.getClosingMonth() != null ? req.getClosingMonth() : YearMonth.from(req.getDate()).toString();
        return new LoanPaymentCommand(liabilityId, terms.getContractNo(), req.getInstallmentNo(),
                nz(req.getPrincipal()), nz(req.getInterest()), req.getAccountFrom(), req.getFundId(), req.getDate(),
                month, ownerType(req.getOwnerType()), req.getNote(), req.getRequestId());
    }

    /** Kết quả trả nợ gồm giao dịch gốc và giao dịch lãi. */
    private LoanPaymentResultDTO result(LoanPaymentGroup g) {
        return new LoanPaymentResultDTO(g.paymentGroup(),
                g.principalTransaction() != null ? transactionService.toResponseWithWarnings(g.principalTransaction()) : null,
                g.interestTransaction() != null ? transactionService.toResponseWithWarnings(g.interestTransaction()) : null);
    }

    /** Các thay đổi điều khoản kèm tên người tạo. */
    private List<TermChangeDTO> termChangeDtos(List<LoanTermChange> changes) {
        List<TermChangeDTO> dtos = loanMapper.toTermChangeDtos(changes);
        Map<UUID, String> names = userRepo.usernamesInFamily(familyContext.getCurrentFamilyId(), dtos.stream()
                .map(TermChangeDTO::getCreatedBy).filter(Objects::nonNull).collect(Collectors.toSet()));
        dtos.forEach(d -> d.setCreatedByName(d.getCreatedBy() != null ? names.get(d.getCreatedBy()) : null));
        return dtos;
    }

    /** Người chi, mặc định là cả gia đình. */
    private static OwnerType ownerType(String s) {
        return s != null && !s.isBlank() ? OwnerType.valueOf(s) : OwnerType.FAMILY;
    }

    /** Giá trị null thành giá trị rỗng / 0. */
    private static long nz(Long v) {
        return v == null ? 0 : v;
    }

    /** Chuỗi trống thành null. */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
