package com.familyfinance.ledger;

import com.familyfinance.dto.DebtOverviewDTO;
import com.familyfinance.dto.DebtOverviewItemDTO;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 004 US3 / T029: màn hình quản lý nợ tổng hợp. */
class DebtOverviewIT extends AbstractLedgerIT {

    private static DebtOverviewItemDTO item(DebtOverviewDTO o, UUID id) {
        return o.getItems().stream().filter(i -> i.getLiabilityId().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void overview_listsAllDebtsWithMonthlyDue() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID loan = newLoan();
        UUID bnpl = newLiability(fam, 3_000_000L);

        DebtOverviewDTO o = loanService.overview(LocalDate.of(2026, 12, 10));
        assertThat(o.getMonth()).isEqualTo("2026-12");
        assertThat(o.getItems()).hasSize(2);
        assertThat(o.getTotalDueThisMonth()).isEqualTo(11_790_227L);
        assertThat(o.getTotalRemaining()).isEqualTo(1_974_810_000L + 3_000_000L);

        DebtOverviewItemDTO l = item(o, loan);
        assertThat(l.isHasLoanTerms()).isTrue();
        assertThat(l.getCurrentInstallment().getInstallmentNo()).isEqualTo(6);
        assertThat(l.getCurrentInstallment().getStatus()).isEqualTo("UPCOMING");
        assertThat(l.getDueAmount()).isEqualTo(11_790_227L);
        assertThat(l.getInterestPaidTotal()).isZero();

        DebtOverviewItemDTO b = item(o, bnpl);
        assertThat(b.isHasLoanTerms()).isFalse();
        assertThat(b.getCurrentInstallment()).isNull();
        assertThat(b.getRemaining()).isEqualTo(3_000_000L);

        // Quá hạn 3 ngày.
        DebtOverviewItemDTO late = item(loanService.overview(LocalDate.of(2026, 12, 27)), loan);
        assertThat(late.getCurrentInstallment().getStatus()).isEqualTo("OVERDUE");
        assertThat(late.getCurrentInstallment().getOverdueDays()).isEqualTo(3);

        // Gia đình khác không thấy.
        UUID other = newFamily();
        loginAs(newUser(other), other);
        assertThat(loanService.overview(LocalDate.of(2026, 12, 10)).getItems()).isEmpty();
    }

    /* ======================= 007 US3 (T048) ======================= */

    @org.springframework.beans.factory.annotation.Autowired
    com.familyfinance.service.LiabilityService liabilityService;

    @Test
    void overview007_upcomingProgressAndStatus() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID loan = newLoan();

        // (a) kỳ 6 (24/12/2026) nằm trong 30 ngày, khớp gợi ý trả nợ.
        DebtOverviewDTO o = loanService.overview(LocalDate.of(2026, 12, 10));
        var up = o.getUpcoming().stream().filter(u -> u.getLiabilityId().equals(loan)).toList();
        assertThat(up).hasSize(1);
        var s = loanService.suggestion(loan, LocalDate.of(2026, 12, 10));
        assertThat(up.get(0).getInstallmentNo()).isEqualTo(s.getInstallmentNo());
        assertThat(up.get(0).getPrincipal()).isEqualTo(s.getPrincipal());
        assertThat(up.get(0).getInterest()).isEqualTo(s.getInterest());
        assertThat(up.get(0).getTotal()).isEqualTo(11_790_227L);

        // (c) tiến độ.
        DebtOverviewItemDTO l = item(o, loan);
        assertThat(l.getProgressPct()).isNotNull();
        assertThat(l.getDisplayStatus()).isEqualTo("ACTIVE");
        assertThat(l.getNextDueDate()).isEqualTo(LocalDate.of(2026, 12, 24));
        assertThat(l.getLender()).isEqualTo("CN DONG DA");

        // (b) quá hạn: kỳ 6 quá hạn đứng đầu, kỳ 7 (24/01/2027) là phần tử khác với số khác.
        DebtOverviewDTO late = loanService.overview(LocalDate.of(2026, 12, 27));
        var lateUp = late.getUpcoming().stream().filter(u -> u.getLiabilityId().equals(loan)).toList();
        assertThat(lateUp).hasSize(2);
        assertThat(lateUp.get(0).getInstallmentNo()).isEqualTo(6);
        assertThat(lateUp.get(0).getOverdueDays()).isEqualTo(3);
        assertThat(lateUp.get(1).getInstallmentNo()).isEqualTo(7);
        assertThat(lateUp.get(1).getTotal()).isNotEqualTo(lateUp.get(0).getTotal());
        assertThat(late.getOverdueCount()).isEqualTo(1);
        assertThat(item(late, loan).getDisplayStatus()).isEqualTo("OVERDUE");

        // FR-021: đếm theo kỳ — 25/01/2027 kỳ 6 và kỳ 7 đều quá hạn -> 2 kỳ (cùng một khoản).
        DebtOverviewDTO two = loanService.overview(LocalDate.of(2027, 1, 25));
        assertThat(two.getUpcoming().stream().filter(u -> u.getLiabilityId().equals(loan) && u.getOverdueDays() > 0))
                .hasSize(2);
        assertThat(two.getOverdueCount()).isEqualTo(2);
    }

    @Test
    void createAndUpdate_debtWithoutSchedule() {
        UUID fam = newFamily();
        loginAs(newUser(fam), fam);
        UUID loan = newLoan();
        long before = loanService.overview(LocalDate.of(2026, 12, 10)).getTotalRemaining();

        var req = new com.familyfinance.dto.LiabilityCreateRequest();
        req.setName("Vay bố mẹ sửa nhà");
        req.setCreditorType("PARENTS");
        req.setAmount(100_000_000L);
        req.setStartDate(LocalDate.of(2026, 10, 1));
        req.setDueDate(LocalDate.of(2026, 11, 1));
        req.setRequestId("debt-1");
        var created = liabilityService.create(req);
        assertThat(liabilityService.create(req).getId()).isEqualTo(created.getId());   // không tạo trùng

        DebtOverviewDTO o = loanService.overview(LocalDate.of(2026, 12, 10));
        assertThat(o.getTotalRemaining()).isEqualTo(before + 100_000_000L);
        DebtOverviewItemDTO d = item(o, created.getId());
        assertThat(d.getDisplayStatus()).isEqualTo("OVERDUE");          // (d) quá hẹn trả
        assertThat(d.getDueDate()).isEqualTo(LocalDate.of(2026, 11, 1));

        // (f) sửa thông tin chung: không đổi dư nợ / lịch.
        long remainingBefore = remaining(loan);
        var upd = new com.familyfinance.dto.LiabilityUpdateRequest();
        upd.setName("Vay LD mới tên");
        upd.setNote("ghi chú");
        upd.setLender("CN HOAN KIEM");
        upd.setVersion(item(o, loan).getVersion());
        liabilityService.update(loan, upd);
        DebtOverviewItemDTO after = item(loanService.overview(LocalDate.of(2026, 12, 10)), loan);
        assertThat(after.getName()).isEqualTo("Vay LD mới tên");
        assertThat(after.getLender()).isEqualTo("CN HOAN KIEM");
        assertThat(remaining(loan)).isEqualTo(remainingBefore);

        // (g) phiên bản cũ -> xung đột.
        assertThat(errorCode(() -> liabilityService.update(loan, upd))).isEqualTo("LIABILITY_VERSION_CONFLICT");
    }
}
