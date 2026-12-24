package com.familyfinance.ledger;

import com.familyfinance.common.BusinessException;
import com.familyfinance.dto.gmail.GmailLinkDTO;
import com.familyfinance.dto.gmail.GmailLinkUpdateRequest;
import com.familyfinance.service.gmail.GmailLinkService;
import com.familyfinance.service.gmail.GmailLogService;
import com.familyfinance.service.gmail.GmailMessageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 009 T044 / T060: người dùng chỉ thấy và thao tác được dữ liệu Gmail của gia đình mình (FR-013), và không token nào
 * rời server (FR-015, SC-004).
 */
class GmailAccessIT extends GmailTestSupport {

    @Autowired
    GmailLinkService links;

    @Autowired
    GmailLogService logs;

    @Autowired
    GmailMessageService messages;

    @Autowired
    com.familyfinance.service.gmail.GmailSyncService sync;

    @Autowired
    ObjectMapper om;

    private static String code(Runnable r) {
        try {
            r.run();
        } catch (BusinessException e) {
            return e.getCode();
        }
        return null;
    }

    @Test
    void otherFamilyCannotSeeOrTouchLinks_andNoTokensInJson() throws Exception {
        UUID f1 = newFamily();
        UUID f2 = newFamily();
        Long l1 = newLink(f1, mailbox());
        Long l2 = newLink(f2, mailbox());
        UUID run1 = UUID.randomUUID();
        jdbc.update("INSERT INTO gmail_sync_runs (id, family_id, link_id, trigger, status, started_at) VALUES (?, ?, ?, 'AUTO', 'SUCCESS', now())",
                run1, f1, l1);
        Long msg1 = jdbc.queryForObject("""
                INSERT INTO gmail_messages (family_id, mailbox_email, message_id, link_id, status, attempts)
                VALUES (?, 'x@gmail.com', 'm1', ?, 'FAILED', 3) RETURNING id
                """, Long.class, f1, l1);

        loginAs(newUser(f2), f2);
        assertThat(links.list()).extracting(GmailLinkDTO::getId).containsExactly(l2);

        GmailLinkUpdateRequest rename = new GmailLinkUpdateRequest();
        rename.setLabel("x");
        assertThat(code(() -> links.update(l1, rename))).isEqualTo("GMAIL_LINK_NOT_FOUND");
        assertThat(code(() -> links.unlink(l1))).isEqualTo("GMAIL_LINK_NOT_FOUND");
        assertThat(count("SELECT count(*) FROM gmail_account WHERE id = ?", l1)).isEqualTo(1);

        // T060: đồng bộ, nhật ký, email của gia đình khác
        assertThat(code(() -> sync.startManual(l1))).isEqualTo("GMAIL_LINK_NOT_FOUND");
        assertThat(code(() -> logs.getRun(run1))).isEqualTo("GMAIL_RUN_NOT_FOUND");
        assertThat(code(() -> messages.retry(msg1))).isEqualTo("GMAIL_MESSAGE_NOT_FOUND");
        assertThat(code(() -> messages.ignore(msg1))).isEqualTo("GMAIL_MESSAGE_NOT_FOUND");
        assertThat(logs.listRuns(null, false, 0, 20).getItems()).noneMatch(r -> r.getId().equals(run1));
        assertThat(messages.listFailed(null)).isEmpty();
        assertThat(links.overview().getActionRequired().getExhaustedEmails()).isZero();

        // Không token nào trong JSON trả ra
        String json = om.writeValueAsString(links.list()) + om.writeValueAsString(links.overview());
        assertThat(json).doesNotContain("accessToken").doesNotContain("refreshToken").doesNotContain("expiry")
                .doesNotContain("\"at\"").doesNotContain("\"rt\"");
    }
}
