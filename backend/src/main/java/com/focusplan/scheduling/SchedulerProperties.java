package com.focusplan.scheduling;

import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.scheduler.*}: defaults for users who haven't changed their planner settings, and fixed rules.
 *
 * @param dailyFocusLimitMinutes default most focus planned into one day
 * @param workStart              default start of the working day (local time)
 * @param workEnd                default end of the working day
 * @param minChunkMinutes        shortest piece a split task is cut into
 * @param defaultTaskMinutes     length assumed for a task without an estimate
 * @param horizonDays            default number of days to plan, today included
 */
@ConfigurationProperties(prefix = "app.scheduler")
public record SchedulerProperties(Integer dailyFocusLimitMinutes, LocalTime workStart, LocalTime workEnd,
        Integer minChunkMinutes, Integer defaultTaskMinutes, Integer horizonDays) {

    public SchedulerProperties {
        dailyFocusLimitMinutes = dailyFocusLimitMinutes == null ? 240 : dailyFocusLimitMinutes;
        workStart = workStart == null ? LocalTime.of(9, 0) : workStart;
        workEnd = workEnd == null ? LocalTime.of(18, 0) : workEnd;
        minChunkMinutes = minChunkMinutes == null ? 25 : minChunkMinutes;
        defaultTaskMinutes = defaultTaskMinutes == null ? 30 : defaultTaskMinutes;
        horizonDays = horizonDays == null ? 7 : horizonDays;
    }
}
