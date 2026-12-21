package com.focusplan.ai;

import java.util.Map;

/**
 * @param system    instructions for the model
 * @param prompt    the user-turn content, including any user-supplied text
 * @param schema    JSON Schema the reply must follow (objects with {@code additionalProperties: false})
 * @param maxTokens upper bound on the reply's length
 */
public record LlmRequest(String system, String prompt, Map<String, Object> schema, int maxTokens) {}
