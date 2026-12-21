package com.focusplan.ai;

/**
 * A large language model that answers with JSON. Provider-neutral: features build an {@link LlmRequest} and
 * validate what comes back; only the implementation knows which provider it talks to.
 */
public interface LlmClient {

    /**
     * Sends the request and returns the model's reply, which should be a JSON document matching
     * {@link LlmRequest#schema()}. Callers must still validate it.
     *
     * @throws LlmException if the model can't be reached, declines, or its answer is cut off
     */
    String generateJson(LlmRequest request);

    /** False when no provider is configured; features then answer 503 instead of calling. */
    default boolean isAvailable() {
        return true;
    }

    /** Who answers, for telling users where their text goes, e.g. "Groq". */
    default String providerName() {
        return "the AI provider";
    }
}
