package com.focusplan.focus;

import com.focusplan.common.error.ConflictException;
import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.focus.FocusDtos.SessionResponse;
import com.focusplan.focus.FocusDtos.StartSessionRequest;
import com.focusplan.planner.TaskService;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FocusService {

    static final String ALREADY_ACTIVE = "You already have a focus session in progress";
    private static final EnumSet<FocusStatus> ACTIVE = EnumSet.of(FocusStatus.RUNNING, FocusStatus.PAUSED);

    private final FocusSessionRepository sessions;
    private final TaskService taskService;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public FocusService(FocusSessionRepository sessions, TaskService taskService, Clock clock,
            ApplicationEventPublisher events) {
        this.sessions = sessions;
        this.taskService = taskService;
        this.clock = clock;
        this.events = events;
    }

    @Transactional
    public SessionResponse start(UUID userId, StartSessionRequest request) {
        taskService.requireOwned(userId, request.taskId());
        if (sessions.findFirstByUserIdAndStatusIn(userId, ACTIVE).isPresent()) {
            throw new ConflictException(ALREADY_ACTIVE);
        }
        Instant now = clock.instant();
        try {
            FocusSession session = sessions.saveAndFlush(new FocusSession(userId, request.taskId(), request.plannedMinutes(), now));
            events.publishEvent(FocusSessionChanged.of(session, now));
            return SessionResponse.from(session, now);
        } catch (DataIntegrityViolationException e) {
            // Two starts raced; the unique index let only one through.
            throw new ConflictException(ALREADY_ACTIVE);
        }
    }

    @Transactional(readOnly = true)
    public Optional<SessionResponse> current(UUID userId) {
        Instant now = clock.instant();
        return sessions.findFirstByUserIdAndStatusIn(userId, ACTIVE).map(s -> SessionResponse.from(s, now));
    }

    @Transactional(readOnly = true)
    public SessionResponse get(UUID userId, UUID sessionId) {
        return SessionResponse.from(owned(userId, sessionId), clock.instant());
    }

    @Transactional
    public SessionResponse pause(UUID userId, UUID sessionId) {
        return apply(userId, sessionId, FocusSession::pause);
    }

    @Transactional
    public SessionResponse resume(UUID userId, UUID sessionId) {
        return apply(userId, sessionId, FocusSession::resume);
    }

    @Transactional
    public SessionResponse end(UUID userId, UUID sessionId) {
        return apply(userId, sessionId, FocusSession::end);
    }

    private SessionResponse apply(UUID userId, UUID sessionId, BiConsumer<FocusSession, Instant> action) {
        FocusSession session = owned(userId, sessionId);
        Instant now = clock.instant();
        action.accept(session, now);
        events.publishEvent(FocusSessionChanged.of(session, now));
        return SessionResponse.from(session, now);
    }

    private FocusSession owned(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Focus session not found"));
    }
}
