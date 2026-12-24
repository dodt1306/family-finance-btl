package com.familyfinance.service.auth;

import com.familyfinance.domain.enumtype.FamilyActivityType;
import com.familyfinance.repository.AuthThrottleRepo;
import com.familyfinance.repository.FamilyInvitationRepo;
import com.familyfinance.repository.PasswordResetTokenRepo;
import com.familyfinance.repository.UserSessionRepo;
import com.familyfinance.service.family.FamilyActivityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 010 contracts §E: việc bảo trì xác thực. AuthMaintenanceScheduler gọi theo lịch; test gọi trực tiếp.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthMaintenanceService {

    private final FamilyInvitationRepo invitationRepo;
    private final UserSessionRepo sessionRepo;
    private final AuthThrottleRepo throttleRepo;
    private final PasswordResetTokenRepo resetTokenRepo;
    private final FamilyActivityService activities;
    private final Clock clock;

    /** Lời mời quá hạn → EXPIRED, ghi INVITATION_EXPIRED với actor = Hệ thống, occurred_at = expires_at. */
    @Transactional
    public int expireInvitations() {
        List<Object[]> rows = invitationRepo.expireDue(clock.instant());
        for (Object[] r : rows) {
            Map<String, Object> details = new HashMap<>();
            details.put("note", r[2]);
            activities.record((UUID) r[1], FamilyActivityType.INVITATION_EXPIRED, null, null, (UUID) r[0], details,
                    toInstant(r[3]));
        }
        if (!rows.isEmpty()) {
            log.info("Đã chuyển {} lời mời quá hạn sang EXPIRED", rows.size());
        }
        return rows.size();
    }

    /** Dọn phiên (hết hạn / thu hồi quá 30 ngày), bộ đếm chống dò (> 1 ngày), token đặt lại mật khẩu (> 7 ngày). */
    @Transactional
    public void cleanup() {
        Instant now = clock.instant();
        int sessions = sessionRepo.deleteStale(now.minus(Duration.ofDays(30)));
        int throttles = throttleRepo.deleteStale(now.minus(Duration.ofDays(1)));
        int tokens = resetTokenRepo.deleteOlderThan(now.minus(Duration.ofDays(7)));
        log.info("Dọn dẹp xác thực: {} phiên, {} bộ đếm, {} token đặt lại mật khẩu", sessions, throttles, tokens);
    }

    /** Đổi thời điểm từ truy vấn native sang Instant. */
    private static Instant toInstant(Object v) {
        if (v instanceof Instant i) {
            return i;
        }
        if (v instanceof OffsetDateTime o) {
            return o.toInstant();
        }
        if (v instanceof Timestamp t) {
            return t.toInstant();
        }
        throw new IllegalArgumentException("Không đọc được thời điểm: " + v);
    }
}
