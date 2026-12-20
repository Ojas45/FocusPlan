package com.focusplan.focus;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param staleAfter how long a running or paused session may go untouched before it's abandoned */
@ConfigurationProperties(prefix = "app.focus")
public record FocusProperties(Duration staleAfter) {

    public FocusProperties {
        staleAfter = staleAfter == null ? Duration.ofHours(3) : staleAfter;
    }
}
