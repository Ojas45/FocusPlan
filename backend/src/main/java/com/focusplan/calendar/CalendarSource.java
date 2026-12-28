package com.focusplan.calendar;

import com.focusplan.common.error.BadRequestException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/**
 * Where a calendar may be fetched from. Only the big calendar services: the server opens whatever address a user pastes,
 * so anything else could be used to reach machines that aren't public.
 */
enum CalendarSource {
    GOOGLE("Google Calendar"),
    APPLE("Apple Calendar"),
    OUTLOOK("Outlook");

    private static final Set<String> OUTLOOK_HOSTS =
            Set.of("outlook.live.com", "outlook.office365.com", "outlook.office.com");

    final String label;

    CalendarSource(String label) {
        this.label = label;
    }

    /** The address to fetch: https on one of the known hosts, with nothing hidden in it. */
    static URI address(String pasted) {
        String text = pasted.strip().replaceFirst("(?i)^webcals?://", "https://");
        URI uri;
        try {
            uri = new URI(text);
        } catch (URISyntaxException e) {
            throw new BadRequestException("That doesn't look like a calendar link. Copy the whole address and try again.");
        }
        if (of(uri) == null) {
            throw new BadRequestException("Use a private calendar link from Google Calendar, Apple Calendar or Outlook. "
                    + "It starts with https:// or webcal://.");
        }
        return uri;
    }

    /** Null when the address isn't allowed. */
    static CalendarSource of(URI uri) {
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != 443)) {
            return null;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("calendar.google.com")) return GOOGLE;
        if (host.endsWith(".icloud.com")) return APPLE;
        return OUTLOOK_HOSTS.contains(host) ? OUTLOOK : null;
    }
}
