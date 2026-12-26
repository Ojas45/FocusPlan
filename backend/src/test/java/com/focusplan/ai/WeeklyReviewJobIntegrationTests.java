package com.focusplan.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.focusplan.support.IntegrationTest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Who gets a weekly review, and when. 2030-06-02 is a Sunday; the week started on Monday 27 May. */
class WeeklyReviewJobIntegrationTests extends IntegrationTest {

    private static final LocalDate WEEK = LocalDate.parse("2030-05-27");
    private static final Instant SIX_PM_IN_KOLKATA = Instant.parse("2030-06-02T12:30:00Z");

    @Autowired JdbcClient jdbc;
    private final WeeklyReviewService reviews = mock(WeeklyReviewService.class);
    private final StructuredAi ai = mock(StructuredAi.class);

    @BeforeEach
    void providerIsUp() {
        when(ai.isAvailable()).thenReturn(true);
        when(reviews.generateScheduled(any(), any())).thenReturn(true);
    }

    private int runAt(Instant now) {
        return new WeeklyReviewJob(reviews, ai, jdbc, Clock.fixed(now, ZoneOffset.UTC)).run();
    }

    private UUID userWantingReviews(boolean wanted) {
        UUID id = newUser("Asia/Kolkata").id();
        jdbc.sql("""
                INSERT INTO planner_settings (user_id, daily_focus_limit_minutes, work_start, work_end, weekly_review, updated_at)
                VALUES (:id, 240, '09:00', '18:00', :wanted, now())""")
                .param("id", id).param("wanted", wanted).update();
        return id;
    }

    @Test
    void writesOnSundayEveningInTheUsersTimeZoneForThoseWhoWantIt() {
        UUID wants = userWantingReviews(true);
        UUID optedOut = userWantingReviews(false);
        UUID neverChose = newUser("Asia/Kolkata").id();

        runAt(SIX_PM_IN_KOLKATA.minusSeconds(60));
        runAt(SIX_PM_IN_KOLKATA.minusSeconds(86400));
        verify(reviews, never()).generateScheduled(any(), any());

        assertThat(runAt(SIX_PM_IN_KOLKATA)).isPositive();
        verify(reviews).generateScheduled(wants, WEEK);
        verify(reviews, never()).generateScheduled(optedOut, WEEK);
        verify(reviews, never()).generateScheduled(neverChose, WEEK);
    }

    @Test
    void skipsAWeekThatAlreadyHasAReview() {
        UUID user = userWantingReviews(true);
        jdbc.sql("""
                INSERT INTO weekly_reviews (user_id, week_start, status, created_at, updated_at)
                VALUES (:id, :week, 'READY', now(), now())""").param("id", user).param("week", WEEK).update();
        runAt(SIX_PM_IN_KOLKATA);
        verify(reviews, never()).generateScheduled(user, WEEK);
    }

    @Test
    void doesNothingWithoutAnAiProvider() {
        userWantingReviews(true);
        when(ai.isAvailable()).thenReturn(false);
        assertThat(runAt(SIX_PM_IN_KOLKATA)).isZero();
        verify(reviews, never()).generateScheduled(any(), any());
    }
}
