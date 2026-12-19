package com.focusplan.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Application-specific settings bound from the {@code app.*} namespace. */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Cors cors) {

    public AppProperties {
        if (cors == null) {
            cors = new Cors(List.of());
        }
    }

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }
}
