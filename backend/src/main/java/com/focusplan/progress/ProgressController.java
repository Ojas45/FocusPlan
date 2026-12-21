package com.focusplan.progress;

import com.focusplan.common.security.CurrentUserId;
import com.focusplan.progress.ProgressDtos.FeedResponse;
import com.focusplan.progress.ProgressDtos.HeatmapResponse;
import com.focusplan.progress.ProgressDtos.ProgressResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/progress")
public class ProgressController {

    private final ProgressService progress;

    public ProgressController(ProgressService progress) {
        this.progress = progress;
    }

    /** XP, level, streak (with freeze tokens), totals and every badge, earned or not. */
    @GetMapping
    public ProgressResponse get(@CurrentUserId UUID userId) {
        return progress.progress(userId);
    }

    /** Focus per day for one year, for the heatmap. Days with nothing are left out. */
    @GetMapping("/heatmap")
    public HeatmapResponse heatmap(@CurrentUserId UUID userId, @RequestParam(required = false) Integer year) {
        return progress.heatmap(userId, year);
    }

    @GetMapping("/feed")
    public FeedResponse feed(@CurrentUserId UUID userId, @RequestParam(required = false) Long before,
            @RequestParam(required = false) Integer limit) {
        return progress.feed(userId, before, limit);
    }
}
