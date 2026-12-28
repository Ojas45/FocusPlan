package com.focusplan.calendar;

import com.focusplan.calendar.CalendarDtos.CalendarsView;
import com.focusplan.calendar.CalendarDtos.FeedResponse;
import com.focusplan.calendar.CalendarDtos.ImportRequest;
import com.focusplan.calendar.CalendarDtos.ImportView;
import com.focusplan.common.error.ResourceNotFoundException;
import com.focusplan.common.ratelimit.RateLimit;
import com.focusplan.common.ratelimit.RateLimiter;
import com.focusplan.common.security.CurrentUserId;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/calendars")
public class CalendarController {

    private static final MediaType ICS = new MediaType("text", "calendar", StandardCharsets.UTF_8);

    private final CalendarFeedService feeds;
    private final CalendarImportService imports;
    private final RateLimiter rateLimiter;

    public CalendarController(CalendarFeedService feeds, CalendarImportService imports, RateLimiter rateLimiter) {
        this.feeds = feeds;
        this.imports = imports;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping
    public CalendarsView calendars(@CurrentUserId UUID userId) {
        return new CalendarsView(feeds.isOn(userId), imports.list(userId));
    }

    @PostMapping("/feed")
    public FeedResponse createFeed(@CurrentUserId UUID userId) {
        return new FeedResponse("/api/v1/calendars/feed/" + feeds.createToken(userId) + ".ics");
    }

    @DeleteMapping("/feed")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void turnOffFeed(@CurrentUserId UUID userId) {
        feeds.turnOff(userId);
    }

    /** Read by calendar apps, which can't log in: the unguessable address is the key. */
    @GetMapping("/feed/{token}.ics")
    public ResponseEntity<String> feed(@PathVariable String token, HttpServletRequest http) {
        rateLimiter.consume(RateLimit.CALENDAR_FEED_PER_IP, http.getRemoteAddr());
        String calendar = feeds.calendar(token).orElseThrow(() -> new ResourceNotFoundException("Calendar not found"));
        return ResponseEntity.ok().contentType(ICS).cacheControl(CacheControl.noStore()).body(calendar);
    }

    @PostMapping("/imports")
    @ResponseStatus(HttpStatus.CREATED)
    public ImportView add(@CurrentUserId UUID userId, @Valid @RequestBody ImportRequest request) {
        rateLimiter.consume(RateLimit.CALENDAR_SYNC_PER_USER, userId.toString());
        return imports.add(userId, request.url());
    }

    @PostMapping("/imports/{id}/sync")
    public ImportView sync(@CurrentUserId UUID userId, @PathVariable UUID id) {
        rateLimiter.consume(RateLimit.CALENDAR_SYNC_PER_USER, userId.toString());
        return imports.syncNow(userId, id);
    }

    @DeleteMapping("/imports/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@CurrentUserId UUID userId, @PathVariable UUID id) {
        imports.remove(userId, id);
    }
}
