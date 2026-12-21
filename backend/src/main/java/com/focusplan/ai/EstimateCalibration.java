package com.focusplan.ai;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptive estimates: how long this user's tasks really take compared with their estimates.
 *
 * <p>Looks at the user's last {@value #MAX_SAMPLES} tasks done in the past {@value #LOOKBACK_DAYS} days that had an
 * estimate and at least a minute of completed focus, and takes the median of actual/estimated (so one forgotten
 * timer doesn't skew it). With few samples the ratio is pulled toward 1: {@code 1 + (median - 1) * n / (n + 5)}.
 * It's clamped to [{@value #MIN_RATIO}, {@value #MAX_RATIO}].
 */
@Service
public class EstimateCalibration {

    static final int LOOKBACK_DAYS = 90;
    static final int MAX_SAMPLES = 50;
    static final int MIN_SAMPLES = 3;
    static final double MIN_RATIO = 0.5;
    static final double MAX_RATIO = 2.5;
    private static final int PRIOR_WEIGHT = 5;

    /** @param sampleSize tasks the ratio is based on; 0 means "no data, ratio 1" */
    public record Calibration(double ratio, int sampleSize) {

        public static final Calibration NONE = new Calibration(1.0, 0);

        /** An estimate corrected by the ratio, rounded to 5 minutes, within 5..1440. */
        public int adjust(int estimatedMinutes) {
            long rounded = Math.round(estimatedMinutes * ratio / 5.0) * 5;
            return (int) Math.max(5, Math.min(1440, rounded));
        }
    }

    private final JdbcClient jdbc;
    private final Clock clock;

    public EstimateCalibration(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Calibration forUser(UUID userId) {
        Sample sample = jdbc.sql("""
                WITH done AS (
                    SELECT t.id, t.estimated_minutes * 60.0 AS estimated, SUM(s.focused_seconds) AS actual
                      FROM tasks t
                      JOIN focus_sessions s ON s.task_id = t.id AND s.status = 'COMPLETED'
                     WHERE t.user_id = :userId
                       AND t.status = 'DONE'
                       AND t.estimated_minutes IS NOT NULL
                       AND t.completed_at >= :since
                     GROUP BY t.id, t.estimated_minutes, t.completed_at
                    HAVING SUM(s.focused_seconds) >= 60
                     ORDER BY t.completed_at DESC
                     LIMIT :maxSamples
                )
                SELECT COUNT(*) AS n, PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY actual / estimated) AS median
                  FROM done
                """)
                .param("userId", userId)
                .param("since", java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(LOOKBACK_DAYS))))
                .param("maxSamples", MAX_SAMPLES)
                .query((rs, n) -> new Sample(rs.getInt("n"), rs.getDouble("median")))
                .single();
        return calibrate(sample.n(), sample.median());
    }

    static Calibration calibrate(int samples, double median) {
        if (samples < MIN_SAMPLES || !(median > 0)) {
            return new Calibration(1.0, samples);
        }
        double shrunk = 1 + (median - 1) * samples / (samples + (double) PRIOR_WEIGHT);
        double ratio = Math.max(MIN_RATIO, Math.min(MAX_RATIO, shrunk));
        return new Calibration(Math.round(ratio * 100) / 100.0, samples);
    }

    private record Sample(int n, double median) {}
}
