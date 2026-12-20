package com.focusplan.stats;

import com.focusplan.common.security.CurrentUserId;
import com.focusplan.stats.StatsDtos.StreakStats;
import com.focusplan.stats.StatsDtos.TodayStats;
import com.focusplan.stats.StatsDtos.WeekStats;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stats")
public class StatsController {

    private final StatsService stats;

    public StatsController(StatsService stats) {
        this.stats = stats;
    }

    @GetMapping("/today")
    public TodayStats today(@CurrentUserId UUID userId) {
        return stats.today(userId);
    }

    /** Focus per day and per goal for the 7 days from {@code start} (default: this week's Monday). */
    @GetMapping("/week")
    public WeekStats week(@CurrentUserId UUID userId,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start) {
        return stats.week(userId, start);
    }

    @GetMapping("/streak")
    public StreakStats streak(@CurrentUserId UUID userId) {
        return stats.streak(userId);
    }
}
