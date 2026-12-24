package com.familyfinance.gmail;

import com.familyfinance.domain.enumtype.GmailDisplayStatus;
import com.familyfinance.domain.enumtype.GmailLinkStatus;
import org.junit.jupiter.api.Test;

import static com.familyfinance.domain.enumtype.GmailDisplayStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

/** 009 T042: thứ tự ưu tiên trạng thái hiển thị (research R11). JUnit thuần. */
class GmailDisplayStatusTest {

    private static GmailDisplayStatus r(GmailLinkStatus s, boolean paused, boolean running) {
        return GmailDisplayStatus.resolve(s, paused, running);
    }

    @Test
    void needsReconnectWinsOverEverything() {
        assertThat(r(GmailLinkStatus.NEEDS_RECONNECT, true, true)).isEqualTo(NEEDS_RECONNECT);
        assertThat(r(GmailLinkStatus.NEEDS_RECONNECT, false, false)).isEqualTo(NEEDS_RECONNECT);
    }

    @Test
    void runningWinsOverPausedAndErrors() {
        assertThat(r(GmailLinkStatus.ACTIVE, true, true)).isEqualTo(SYNCING);
        assertThat(r(GmailLinkStatus.TEMP_ERROR, false, true)).isEqualTo(SYNCING);
        assertThat(r(GmailLinkStatus.INITIAL_SYNC, true, true)).isEqualTo(INITIAL_SYNCING);
    }

    @Test
    void pausedWinsOverTempError() {
        assertThat(r(GmailLinkStatus.TEMP_ERROR, true, false)).isEqualTo(PAUSED);
        assertThat(r(GmailLinkStatus.ACTIVE, true, false)).isEqualTo(PAUSED);
    }

    @Test
    void restingStates() {
        assertThat(r(GmailLinkStatus.TEMP_ERROR, false, false)).isEqualTo(TEMP_ERROR);
        assertThat(r(GmailLinkStatus.INITIAL_SYNC, false, false)).isEqualTo(INITIAL_SYNCING);
        assertThat(r(GmailLinkStatus.ACTIVE, false, false)).isEqualTo(ACTIVE);
        assertThat(ACTIVE.label).isEqualTo("Đang hoạt động");
    }
}
