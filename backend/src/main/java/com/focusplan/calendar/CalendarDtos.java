package com.focusplan.calendar;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CalendarDtos {

    private CalendarDtos() {}

    /** @param lastError why the last sync failed, or null if it worked */
    public record ImportView(UUID id, String name, Instant lastSyncedAt, String lastError, int upcoming) {}

    public record CalendarsView(boolean feedOn, List<ImportView> imports) {}

    /** @param path to append to the API's address; shown once, since only a hash is stored */
    public record FeedResponse(String path) {}

    public record ImportRequest(@NotBlank @Size(max = 2000) String url) {}
}
