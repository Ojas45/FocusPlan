package com.focusplan.calendar;

import com.focusplan.common.error.BadRequestException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Downloads a calendar. Its errors are written for the user and never contain the address, which is private. */
@Component
public class CalendarFetcher {

    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 3;
    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();

    public String fetch(URI address) {
        URI uri = address;
        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                CalendarSource source = CalendarSource.of(uri);
                if (source == null) break; // Redirected somewhere we don't go.
                HttpResponse<InputStream> response = http.send(HttpRequest.newBuilder(uri).timeout(TIMEOUT)
                        .header("Accept", "text/calendar").header("User-Agent", "calendar-import").build(),
                        HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream body = response.body()) {
                    int status = response.statusCode();
                    if (status >= 300 && status < 400 && response.headers().firstValue("Location").isPresent()) {
                        uri = uri.resolve(response.headers().firstValue("Location").get());
                        continue;
                    }
                    if (status == 401 || status == 403 || status == 404 || status == 410) {
                        throw new BadRequestException(source.label + " doesn't recognise this link. It may have been reset: "
                                + "copy the current private link and add it again.");
                    }
                    if (status != 200) {
                        throw new BadRequestException(source.label + " didn't answer properly. Try again later.");
                    }
                    return read(body);
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new BadRequestException("Couldn't reach the calendar. Try again later.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BadRequestException("Couldn't reach the calendar. Try again later.");
        }
        throw new BadRequestException("This link leads to a page that isn't a calendar. Copy the private link again.");
    }

    static String read(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new BadRequestException("This calendar is too big to import.");
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
