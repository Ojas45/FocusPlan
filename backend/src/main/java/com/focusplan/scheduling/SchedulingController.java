package com.focusplan.scheduling;

import com.focusplan.common.security.CurrentUserId;
import com.focusplan.scheduling.SchedulingDtos.ScheduleRequest;
import com.focusplan.scheduling.SchedulingDtos.ScheduleResult;
import com.focusplan.scheduling.SchedulingDtos.SettingsRequest;
import com.focusplan.scheduling.SchedulingDtos.SettingsView;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class SchedulingController {

    private final SchedulingService scheduling;

    public SchedulingController(SchedulingService scheduling) {
        this.scheduling = scheduling;
    }

    @GetMapping("/planner-settings")
    public SettingsView settings(@CurrentUserId UUID userId) {
        return scheduling.settings(userId);
    }

    @PutMapping("/planner-settings")
    public SettingsView updateSettings(@CurrentUserId UUID userId, @Valid @RequestBody SettingsRequest request) {
        return scheduling.updateSettings(userId, request);
    }

    /** Plans unscheduled tasks into free time; {@code dryRun} previews without saving. */
    @PostMapping("/schedule/auto")
    public ScheduleResult schedule(@CurrentUserId UUID userId, @Valid @RequestBody ScheduleRequest request) {
        return scheduling.schedule(userId, request);
    }
}
