package com.familyfinance.repository;

import com.familyfinance.domain.entity.GmailMessage;
import com.familyfinance.domain.enumtype.GmailMessageStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Trạng thái từng email đơn hàng (009 data-model §6) — căn cứ chống trùng và hàng đợi xử lý. */
public interface GmailMessageRepo extends JpaRepository<GmailMessage, Long> {

    /** Thêm mã email mới ở trạng thái PENDING; mã đã biết thì bỏ qua. Trả 1 nếu là mã mới. */
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO gmail_messages (family_id, mailbox_email, message_id, link_id, status)
            VALUES (:familyId, :mailbox, :messageId, :linkId, 'PENDING')
            ON CONFLICT (family_id, mailbox_email, message_id) DO NOTHING
            """, nativeQuery = true)
    int insertPending(@Param("familyId") UUID familyId, @Param("mailbox") String mailbox,
                      @Param("messageId") String messageId, @Param("linkId") Long linkId);

    /** Các email đã biết trong một danh sách mã thư. */
    List<GmailMessage> findByFamilyIdAndMailboxEmailAndMessageIdIn(UUID familyId, String mailboxEmail,
                                                                    Collection<String> messageIds);

    /** Hàng đợi: PENDING và FAILED còn lượt tự xử lý, cũ trước. */
    @Query(value = """
            SELECT * FROM gmail_messages
            WHERE family_id = :familyId AND mailbox_email = :mailbox
              AND (status = 'PENDING' OR (status = 'FAILED' AND attempts < :maxAttempts))
            ORDER BY first_seen_at, id
            LIMIT :limit
            """, nativeQuery = true)
    List<GmailMessage> findQueue(@Param("familyId") UUID familyId, @Param("mailbox") String mailbox,
                                 @Param("maxAttempts") int maxAttempts, @Param("limit") int limit);

    /**
     * Email còn chờ (PENDING) của hộp thư khi lượt kết thúc. Không tính FAILED còn lượt tự xử lý: chúng được thử lại
     * ở chu kỳ thường, không phải ngay sau 1 phút (tránh tiêu hết 3 lần trong vài phút).
     */
    long countByFamilyIdAndMailboxEmailAndStatus(UUID familyId, String mailboxEmail, GmailMessageStatus status);

    /** Email theo mã, chỉ khi thuộc gia đình. */
    Optional<GmailMessage> findByIdAndFamilyId(Long id, UUID familyId);

    /** Các email theo danh sách mã. */
    List<GmailMessage> findByIdIn(Collection<Long> ids);

    /** "Email lỗi" của gia đình; linkId null = mọi hộp thư (kể cả hộp thư đã hủy liên kết). */
    @Query("""
            SELECT m FROM GmailMessage m
            WHERE m.familyId = :familyId AND m.status = com.familyfinance.domain.enumtype.GmailMessageStatus.FAILED
              AND (:linkId IS NULL OR m.linkId = :linkId)
            """)
    List<GmailMessage> findFailed(@Param("familyId") UUID familyId, @Param("linkId") Long linkId);

    /** Liên kết lại cùng địa chỉ: gắn lại link_id cho lịch sử email của hộp thư đó. */
    @Transactional
    @Modifying
    @Query(value = """
            UPDATE gmail_messages SET link_id = :linkId
            WHERE family_id = :familyId AND mailbox_email = :mailbox
            """, nativeQuery = true)
    int relink(@Param("familyId") UUID familyId, @Param("mailbox") String mailbox, @Param("linkId") Long linkId);

    /** Số email theo trạng thái. */
    long countByFamilyIdAndStatus(UUID familyId, GmailMessageStatus status);

    /** "Cần bạn xử lý": FAILED đã hết lượt tự xử lý (FR-003, FR-024). */
    @Query(value = """
            SELECT count(*) FROM gmail_messages
            WHERE family_id = :familyId AND status = 'FAILED' AND attempts >= :maxAttempts
            """, nativeQuery = true)
    long countExhausted(@Param("familyId") UUID familyId, @Param("maxAttempts") int maxAttempts);

    /**
     * Số đơn còn tồn tại theo hộp thư (data-model §6): join orders qua email_id, nên tính cả đơn nhập trước 009 và
     * bỏ đơn đã bị xóa.
     */
    @Query(value = """
            SELECT m.mailbox_email AS mailbox, count(*) AS total,
                   count(*) FILTER (WHERE o.created_at >= now() - interval '30 days') AS last30Days
            FROM gmail_messages m
            JOIN orders o ON o.family_id = m.family_id AND o.email_id = m.message_id
            WHERE m.family_id = :familyId
            GROUP BY m.mailbox_email
            """, nativeQuery = true)
    List<OrdersImportedRow> countOrdersImported(@Param("familyId") UUID familyId);

    /** Số đơn đã nhập theo hộp thư. */
    interface OrdersImportedRow {
        String getMailbox();

        long getTotal();

        long getLast30Days();
    }
}
