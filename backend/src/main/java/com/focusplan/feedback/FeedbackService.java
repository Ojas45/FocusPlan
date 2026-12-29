package com.focusplan.feedback;

import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import com.focusplan.user.UserService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FeedbackService {

    static final int INBOX_SIZE = 200;

    public enum Kind { IDEA, PROBLEM, OTHER }

    /** @param email who sent it, so the owner can answer */
    public record FeedbackView(UUID id, Kind kind, String message, String page, String email, Instant createdAt) {}

    private final JdbcClient jdbc;
    private final UserService users;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    public FeedbackService(JdbcClient jdbc, UserService users, RateLimiter rateLimiter, Clock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    @Transactional
    public void send(UUID userId, Kind kind, String message, String page) {
        rateLimiter.consume(RateLimit.FEEDBACK_PER_USER, userId.toString());
        jdbc.sql("""
                INSERT INTO feedback (id, user_id, kind, message, page, created_at)
                VALUES (:id, :userId, :kind, :message, :page, :now)""")
                .param("id", UUID.randomUUID()).param("userId", userId).param("kind", kind.name())
                .param("message", message.strip()).param("page", page)
                .param("now", Timestamp.from(clock.instant())).update();
    }

    /** The newest messages, for the site's owner only. Everyone else gets the same 404 as for a page that isn't there. */
    @Transactional(readOnly = true)
    public List<FeedbackView> inbox(UUID userId) {
        if (!users.getById(userId).owner()) {
            throw new ResourceNotFoundException("Not found");
        }
        return jdbc.sql("""
                SELECT f.id, f.kind, f.message, f.page, u.email, f.created_at
                FROM feedback f JOIN users u ON u.id = f.user_id
                ORDER BY f.created_at DESC, f.id LIMIT :size""")
                .param("size", INBOX_SIZE)
                .query((rs, row) -> new FeedbackView(rs.getObject("id", UUID.class), Kind.valueOf(rs.getString("kind")),
                        rs.getString("message"), rs.getString("page"), rs.getString("email"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }
}
