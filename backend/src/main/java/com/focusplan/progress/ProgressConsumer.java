package com.focusplan.progress;

import com.focusplan.events.DomainEvent;
import com.focusplan.events.EventConsumer;
import com.focusplan.events.EventOutbox;
import com.focusplan.events.EventType;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Keeps daily stats, XP, the streak snapshot and badges up to date. Steps run in a fixed order in one transaction
 * (stats, then XP, then streak and level, then badges), so each rule sees the results of the ones before it.
 * Level-ups and new badges are published as events of their own, for the activity feed.
 */
@Component
public class ProgressConsumer implements EventConsumer {

    private final ProgressRepository repo;
    private final EventOutbox outbox;
    private final UserService users;
    private final Clock clock;

    public ProgressConsumer(ProgressRepository repo, EventOutbox outbox, UserService users, Clock clock) {
        this.repo = repo;
        this.outbox = outbox;
        this.users = users;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "progress";
    }

    @Override
    public void handle(DomainEvent event) {
        UUID userId = event.userId();
        if (event.type() == EventType.BADGE_EARNED || event.type() == EventType.LEVEL_UP || !repo.userExists(userId)) {
            return; // our own follow-up events, or the account has been deleted since
        }
        int xpBefore = repo.lockProgress(userId);
        JsonNode p = event.payload();
        switch (event.type()) {
            case SESSION_COMPLETED -> sessionCompleted(userId, p);
            case TASK_COMPLETED -> taskCompleted(userId, p);
            case TASK_MISSED -> repo.addDaily(userId, date(p, "plannedDate"), 0, 0, 0, 1);
            default -> { }
        }
        refresh(userId, xpBefore);
    }

    private void sessionCompleted(UUID userId, JsonNode p) {
        LocalDate day = date(p, "day");
        int focused = p.path("focusedSeconds").asInt();
        int before = repo.focusSecondsOn(userId, day);
        repo.addDaily(userId, day, focused, 1, 0, 0);
        repo.award(userId, "session:" + p.path("sessionId").asString(), XpRules.forSession(focused), day);
        int threshold = StreakCalculator.THRESHOLD_MINUTES * 60;
        if (before < threshold && before + focused >= threshold) {
            repo.award(userId, "day:" + day, XpRules.STREAK_DAY, day);
        }
    }

    private void taskCompleted(UUID userId, JsonNode p) {
        LocalDate day = date(p, "day");
        // Counted once per task, even if it's reopened and completed again.
        if (repo.award(userId, "task:" + p.path("taskId").asString(), XpRules.forTask(p.path("priority").asString()), day)) {
            repo.addDaily(userId, day, 0, 0, 1, 0);
        }
    }

    private void refresh(UUID userId, int xpBefore) {
        Instant now = clock.instant();
        LocalDate today = now.atZone(users.zoneOf(userId)).toLocalDate();
        int xp = repo.totalXp(userId);
        StreakCalculator.Streak streak = StreakCalculator.compute(repo.qualifyingDays(userId), today);
        repo.saveSnapshot(userId, xp, streak, now);

        int level = Levels.levelFor(xp);
        for (int reached = Levels.levelFor(xpBefore) + 1; reached <= level; reached++) {
            outbox.append(EventOutbox.idFor("level", userId, reached), EventType.LEVEL_UP, userId, Map.of("level", reached));
        }

        ProgressRepository.Totals totals = repo.totals(userId);
        Badge.Facts facts = new Badge.Facts(totals.sessions(), totals.focusMinutes(), totals.tasksCompleted(),
                totals.bestDayMinutes(), streak.longest(), level);
        Map<String, Instant> owned = repo.badges(userId);
        for (Badge badge : Badge.values()) {
            if (!owned.containsKey(badge.name()) && badge.earnedBy(facts) && repo.insertBadge(userId, badge, now)) {
                outbox.append(EventOutbox.idFor("badge", userId, badge), EventType.BADGE_EARNED, userId,
                        Map.of("badge", badge.name()));
            }
        }
    }

    private static LocalDate date(JsonNode p, String field) {
        return LocalDate.parse(p.path(field).asString());
    }
}
