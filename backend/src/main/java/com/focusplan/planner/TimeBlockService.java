package com.focusplan.planner;

import com.focusplan.common.error.BadRequestException;
import com.focusplan.common.error.ConflictException;
import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.planner.PlannerDtos.TimeBlockRequest;
import com.focusplan.planner.PlannerDtos.TimeBlockResponse;
import com.focusplan.user.UserService;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TimeBlockService {

    private static final Duration MAX_LENGTH = Duration.ofHours(24);

    private final TimeBlockRepository blocks;
    private final TaskService taskService;
    private final UserService userService;
    private final Clock clock;

    public TimeBlockService(TimeBlockRepository blocks, TaskService taskService, UserService userService, Clock clock) {
        this.blocks = blocks;
        this.taskService = taskService;
        this.userService = userService;
        this.clock = clock;
    }

    /** Blocks overlapping the given days, where days are the user's local calendar days. */
    @Transactional(readOnly = true)
    public List<TimeBlockResponse> list(UUID userId, DateRange range) {
        ZoneId zone = userService.zoneOf(userId);
        return blocks.findOverlapping(userId, range.from().atStartOfDay(zone).toInstant(),
                        range.to().plusDays(1).atStartOfDay(zone).toInstant())
                .stream().map(TimeBlockResponse::from).toList();
    }

    @Transactional
    public TimeBlockResponse create(UUID userId, TimeBlockRequest request) {
        validate(userId, request);
        TimeBlock block = new TimeBlock(userId, request.title().trim(), request.startAt(), request.endAt(),
                request.taskId(), clock.instant());
        block.setKind(kindOf(request));
        return TimeBlockResponse.from(blocks.save(block));
    }

    @Transactional
    public TimeBlockResponse update(UUID userId, UUID blockId, TimeBlockRequest request) {
        TimeBlock block = owned(userId, blockId);
        validate(userId, request);
        block.update(request.title().trim(), request.startAt(), request.endAt(), request.taskId(), clock.instant());
        block.setKind(kindOf(request));
        return TimeBlockResponse.from(block);
    }

    @Transactional
    public void delete(UUID userId, UUID blockId) {
        blocks.delete(owned(userId, blockId));
    }

    private void validate(UUID userId, TimeBlockRequest request) {
        if (!request.endAt().isAfter(request.startAt())) {
            throw new BadRequestException("A time block must end after it starts");
        }
        if (Duration.between(request.startAt(), request.endAt()).compareTo(MAX_LENGTH) > 0) {
            throw new BadRequestException("A time block can be at most 24 hours long");
        }
        taskService.requireOwned(userId, request.taskId());
        if (request.taskId() != null && kindOf(request) != BlockKind.PLAN) {
            throw new BadRequestException("Only a PLAN block can be linked to a task");
        }
    }

    private static BlockKind kindOf(TimeBlockRequest request) {
        return request.kind() != null ? request.kind() : BlockKind.PLAN;
    }

    private TimeBlock owned(UUID userId, UUID blockId) {
        TimeBlock block = blocks.findByIdAndUserId(blockId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Time block not found"));
        if (block.getCalendarId() != null) {
            throw new ConflictException("This comes from a calendar you added. Change it there.");
        }
        return block;
    }
}
