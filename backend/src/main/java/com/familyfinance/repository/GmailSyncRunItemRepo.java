package com.familyfinance.repository;

import com.familyfinance.domain.entity.GmailSyncRunItem;
import com.familyfinance.domain.enumtype.GmailRunItemOutcome;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** Email đã xử lý trong một lượt (009 data-model §5). */
public interface GmailSyncRunItemRepo extends JpaRepository<GmailSyncRunItem, Long> {

    /** Kết quả từng email của một lượt. */
    List<GmailSyncRunItem> findByRunIdOrderByProcessedAtAscIdAsc(UUID runId);

    /** Số email theo kết quả trong một lượt. */
    long countByRunIdAndOutcome(UUID runId, GmailRunItemOutcome outcome);
}
