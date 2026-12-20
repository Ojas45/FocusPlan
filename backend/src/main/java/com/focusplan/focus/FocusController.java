package com.focusplan.focus;

import com.focusplan.common.security.CurrentUserId;
import com.focusplan.focus.FocusDtos.SessionResponse;
import com.focusplan.focus.FocusDtos.StartSessionRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/focus/sessions")
public class FocusController {

    private final FocusService focus;

    public FocusController(FocusService focus) {
        this.focus = focus;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SessionResponse start(@CurrentUserId UUID userId, @Valid @RequestBody(required = false) StartSessionRequest request) {
        return focus.start(userId, request != null ? request : new StartSessionRequest(null, null));
    }

    /** The running or paused session, or 204 when there is none. */
    @GetMapping("/current")
    public ResponseEntity<SessionResponse> current(@CurrentUserId UUID userId) {
        return focus.current(userId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    public SessionResponse get(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return focus.get(userId, id);
    }

    @PostMapping("/{id}/pause")
    public SessionResponse pause(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return focus.pause(userId, id);
    }

    @PostMapping("/{id}/resume")
    public SessionResponse resume(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return focus.resume(userId, id);
    }

    @PostMapping("/{id}/end")
    public SessionResponse end(@CurrentUserId UUID userId, @PathVariable UUID id) {
        return focus.end(userId, id);
    }
}
