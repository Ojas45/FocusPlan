package com.focusplan.ai;

/** Stands in when no provider is configured, so the app runs without an API key. */
public class DisabledLlmClient implements LlmClient {

    @Override
    public String generateJson(LlmRequest request) {
        throw new LlmException(LlmException.Kind.FAILED, "No AI provider is configured");
    }

    @Override
    public boolean isAvailable() {
        return false;
    }
}
