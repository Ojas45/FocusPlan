package com.focusplan.ai;

import com.focusplan.common.error.BadGatewayException;
import com.focusplan.common.error.BadRequestException;
import com.focusplan.common.error.ServiceUnavailableException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks the model for JSON, parses it into {@code type} and checks it with the feature's validator. An answer that
 * doesn't parse or validate is retried once, with the problems spelled out; a second bad answer is a 502.
 */
@Component
public class StructuredAi {

    private static final Logger log = LoggerFactory.getLogger(StructuredAi.class);

    /** Unknown fields are a sign the model drifted from the schema; treat them as invalid. */
    private final ObjectMapper json = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private final LlmClient llm;
    private final MeterRegistry metrics;

    public StructuredAi(LlmClient llm, MeterRegistry metrics) {
        this.llm = llm;
        this.metrics = metrics;
    }

    public boolean isAvailable() {
        return llm.isAvailable();
    }

    public String providerName() {
        return llm.providerName();
    }

    /** Throws 503 when no AI provider is configured. */
    public void requireAvailable() {
        if (!llm.isAvailable()) {
            throw new ServiceUnavailableException("AI features aren't set up on this server yet");
        }
    }

    /**
     * @param validate returns the problems with a parsed answer; empty means it's usable
     */
    public <T> T generate(LlmRequest request, Class<T> type, Function<T, List<String>> validate) {
        requireAvailable();
        Timer.Sample timer = Timer.start(metrics);
        String outcome = "failed";
        try {
            T answer = answer(request, type, validate);
            outcome = "answered";
            return answer;
        } catch (BadRequestException e) {
            outcome = "refused";
            throw e;
        } finally {
            timer.stop(metrics.timer("focusplan.ai.requests", "outcome", outcome));
        }
    }

    private <T> T answer(LlmRequest request, Class<T> type, Function<T, List<String>> validate) {
        List<String> problems = List.of();
        for (int attempt = 1; attempt <= 2; attempt++) {
            LlmRequest current = attempt == 1 ? request : retryOf(request, problems);
            String reply;
            try {
                reply = llm.generateJson(current);
            } catch (LlmException e) {
                switch (e.kind()) {
                    case REFUSED -> throw new BadRequestException("The AI couldn't help with that. Try rephrasing it.");
                    case TRUNCATED -> {
                        problems = List.of("The answer was too long and got cut off. Keep it shorter.");
                        continue;
                    }
                    default -> throw new BadGatewayException("The AI service didn't answer. Try again in a moment.");
                }
            }
            try {
                T parsed = json.readValue(reply, type);
                problems = parsed == null ? List.of("The answer was empty.") : validate.apply(parsed);
                if (problems.isEmpty()) return parsed;
            } catch (JacksonException e) {
                problems = List.of("The answer wasn't valid JSON for the required schema: " + e.getOriginalMessage());
            }
            log.info("AI answer rejected (attempt {}): {}", attempt, problems);
        }
        throw new BadGatewayException("The AI gave an answer we couldn't use. Try again, or rephrase it.");
    }

    private static LlmRequest retryOf(LlmRequest request, List<String> problems) {
        String feedback = "\n\nYour previous answer couldn't be used because:\n- " + String.join("\n- ", problems)
                + "\nAnswer again, following every rule.";
        return new LlmRequest(request.system(), request.prompt() + feedback, request.schema(), request.maxTokens());
    }
}
