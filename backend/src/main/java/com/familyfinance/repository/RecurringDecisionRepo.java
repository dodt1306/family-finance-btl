package com.familyfinance.repository;

import com.familyfinance.domain.entity.RecurringDecision;
import com.familyfinance.domain.enumtype.DecisionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bảng recurring_decisions. */
public interface RecurringDecisionRepo extends JpaRepository<RecurringDecision, RecurringDecision.Key> {

    /** Mọi quyết định của gia đình. */
    List<RecurringDecision> findByFamilyId(UUID familyId);

    /** Quyết định của một khoản trong một tháng. */
    Optional<RecurringDecision> findByRecurringItemIdAndMonth(UUID recurringItemId, String month);

    /** Khoản định kỳ đã có quyết định ở trạng thái này chưa. */
    boolean existsByRecurringItemIdAndStatus(UUID recurringItemId, DecisionStatus status);
}
