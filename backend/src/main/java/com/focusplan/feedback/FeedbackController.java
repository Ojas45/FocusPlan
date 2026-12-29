package com.focusplan.feedback;

import com.focusplan.common.security.CurrentUserId;
import com.focusplan.feedback.FeedbackService.FeedbackView;
import com.focusplan.feedback.FeedbackService.Kind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/feedback")
public class FeedbackController {

    /** @param page only the section, like {@code /rooms}: longer addresses can hold ids and invite codes */
    public record FeedbackRequest(@NotNull Kind kind, @NotBlank @Size(max = 2000) String message,
            @Size(max = 40) @Pattern(regexp = "/[a-z-]*") String page) {}

    private final FeedbackService feedback;

    public FeedbackController(FeedbackService feedback) {
        this.feedback = feedback;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void send(@CurrentUserId UUID userId, @Valid @RequestBody FeedbackRequest request) {
        feedback.send(userId, request.kind(), request.message(), request.page());
    }

    @GetMapping
    public List<FeedbackView> inbox(@CurrentUserId UUID userId) {
        return feedback.inbox(userId);
    }
}
