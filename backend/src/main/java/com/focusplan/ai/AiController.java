package com.focusplan.ai;

import com.focusplan.ai.AiDtos.BreakdownProposal;
import com.focusplan.ai.AiDtos.BreakdownRequest;
import com.focusplan.ai.AiDtos.ConfirmBreakdownRequest;
import com.focusplan.ai.AiDtos.ConfirmBreakdownResponse;
import com.focusplan.ai.WeeklyReviewDtos.GenerateRequest;
import com.focusplan.ai.WeeklyReviewDtos.ReviewView;
import com.focusplan.common.security.CurrentUserId;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
public class AiController {

    private final BreakdownService breakdown;
    private final WeeklyReviewService reviews;
    private final EstimateCalibration calibration;
    private final AiQuota quota;
    private final StructuredAi ai;

    public AiController(BreakdownService breakdown, WeeklyReviewService reviews, EstimateCalibration calibration,
            AiQuota quota, StructuredAi ai) {
        this.breakdown = breakdown;
        this.reviews = reviews;
        this.calibration = calibration;
        this.quota = quota;
        this.ai = ai;
    }

    /** @param provider who answers AI requests, shown next to the buttons that send text to it */
    public record AiStatus(boolean available, String provider, int requestsLeftToday, int chatMessagesLeftToday,
            double estimateRatio, int estimateSamples) {}

    @GetMapping("/status")
    public AiStatus status(@CurrentUserId UUID userId) {
        EstimateCalibration.Calibration cal = calibration.forUser(userId);
        return new AiStatus(ai.isAvailable(), ai.providerName(), ai.isAvailable() ? quota.remaining(userId) : 0,
                ai.isAvailable() ? quota.remaining(userId, AiQuota.Kind.CHAT) : 0, cal.ratio(),
                cal.sampleSize());
    }

    /** Proposes tasks for a goal. Nothing is saved; see {@link #confirm}. */
    @PostMapping("/breakdown")
    public BreakdownProposal breakdown(@CurrentUserId UUID userId, @Valid @RequestBody BreakdownRequest request) {
        return breakdown.propose(userId, request);
    }

    @PostMapping("/breakdown/confirm")
    @ResponseStatus(HttpStatus.CREATED)
    public ConfirmBreakdownResponse confirm(@CurrentUserId UUID userId,
            @Valid @RequestBody ConfirmBreakdownRequest request) {
        return breakdown.confirm(userId, request);
    }

    @GetMapping("/weekly-reviews")
    public List<ReviewView> reviews(@CurrentUserId UUID userId) {
        return reviews.recent(userId);
    }

    @GetMapping("/weekly-reviews/{weekStart}")
    public ReviewView review(@CurrentUserId UUID userId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return reviews.get(userId, weekStart);
    }

    /** Writes the review now (by default for last week, or this week on Sunday). */
    @PostMapping("/weekly-reviews")
    public ReviewView generate(@CurrentUserId UUID userId, @RequestBody(required = false) GenerateRequest request) {
        return reviews.generateNow(userId, request == null ? null : request.weekStart());
    }
}
