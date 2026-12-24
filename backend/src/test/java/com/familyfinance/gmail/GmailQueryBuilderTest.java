package com.familyfinance.gmail;

import com.familyfinance.domain.enumtype.GmailSyncTrigger;
import com.familyfinance.service.gmail.GmailQueryBuilder;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** 009 T034 (research R7): truy vấn Gmail theo kiểu lượt. JUnit thuần. */
class GmailQueryBuilderTest {

    private static final Instant LISTED = Instant.parse("2026-11-20T00:00:00Z");

    @Test
    void initialAndManualScanWholeLookback() {
        assertThat(GmailQueryBuilder.build(GmailSyncTrigger.INITIAL, LISTED, 30))
                .isEqualTo(GmailQueryBuilder.BASE + " newer_than:30d");
        assertThat(GmailQueryBuilder.build(GmailSyncTrigger.MANUAL, LISTED, 90))
                .isEqualTo(GmailQueryBuilder.BASE + " newer_than:90d");
    }

    @Test
    void autoUsesAfterWithTwoDayOverlap() {
        long expected = LISTED.minus(Duration.ofDays(2)).getEpochSecond();
        assertThat(GmailQueryBuilder.build(GmailSyncTrigger.AUTO, LISTED, 30))
                .isEqualTo(GmailQueryBuilder.BASE + " after:" + expected);
    }

    @Test
    void autoWithoutPreviousListingFallsBackToLookback() {
        assertThat(GmailQueryBuilder.build(GmailSyncTrigger.AUTO, null, 7))
                .isEqualTo(GmailQueryBuilder.BASE + " newer_than:7d");
    }

    @Test
    void keepsShopeeCriteria() {
        assertThat(GmailQueryBuilder.BASE).contains("from:shopee").contains("đã giao hàng thành công");
    }
}
