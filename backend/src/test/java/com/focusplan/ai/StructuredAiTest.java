package com.focusplan.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.focusplan.common.error.BadGatewayException;
import com.focusplan.common.error.BadRequestException;
import com.focusplan.common.error.ServiceUnavailableException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class StructuredAiTest {

    record Answer(String word) {}

    private static final LlmRequest REQUEST = new LlmRequest("system", "prompt", Map.of("type", "object"), 100);

    /** Replies in order; an LlmException in the queue is thrown instead. */
    private static final class ScriptedLlm implements LlmClient {
        final Deque<Object> replies = new ArrayDeque<>();
        final List<LlmRequest> requests = new ArrayList<>();

        ScriptedLlm(Object... replies) {
            this.replies.addAll(List.of(replies));
        }

        @Override
        public String generateJson(LlmRequest request) {
            requests.add(request);
            Object next = replies.removeFirst();
            if (next instanceof LlmException e) throw e;
            return (String) next;
        }
    }

    private static List<String> mustBeHello(Answer a) {
        return "hello".equals(a.word()) ? List.of() : List.of("word must be hello");
    }

    @Test
    void aValidFirstAnswerIsUsed() {
        ScriptedLlm llm = new ScriptedLlm("{\"word\":\"hello\"}");
        assertThat(new StructuredAi(llm, new SimpleMeterRegistry()).generate(REQUEST, Answer.class, StructuredAiTest::mustBeHello).word())
                .isEqualTo("hello");
        assertThat(llm.requests).hasSize(1);
    }

    @Test
    void anInvalidAnswerIsRetriedOnceWithTheProblems() {
        ScriptedLlm llm = new ScriptedLlm("{\"word\":\"bye\"}", "{\"word\":\"hello\"}");
        assertThat(new StructuredAi(llm, new SimpleMeterRegistry()).generate(REQUEST, Answer.class, StructuredAiTest::mustBeHello).word())
                .isEqualTo("hello");
        assertThat(llm.requests).hasSize(2);
        assertThat(llm.requests.get(1).prompt()).startsWith("prompt").contains("word must be hello");
        assertThat(llm.requests.get(1).system()).isEqualTo("system");
    }

    @Test
    void brokenJsonAndUnknownFieldsCountAsInvalid() {
        ScriptedLlm llm = new ScriptedLlm("{\"word\":", "{\"word\":\"hello\",\"extra\":1}");
        assertThatThrownBy(() -> new StructuredAi(llm, new SimpleMeterRegistry()).generate(REQUEST, Answer.class, StructuredAiTest::mustBeHello))
                .isInstanceOf(BadGatewayException.class);
        assertThat(llm.requests).as("one retry only").hasSize(2);
        assertThat(llm.requests.get(1).prompt()).contains("wasn't valid JSON");
    }

    @Test
    void aTruncatedAnswerIsRetriedAskingForSomethingShorter() {
        ScriptedLlm llm = new ScriptedLlm(new LlmException(LlmException.Kind.TRUNCATED, "cut"), "{\"word\":\"hello\"}");
        new StructuredAi(llm, new SimpleMeterRegistry()).generate(REQUEST, Answer.class, StructuredAiTest::mustBeHello);
        assertThat(llm.requests.get(1).prompt()).contains("too long");
    }

    @Test
    void aRefusalIsA400AndNotRetried() {
        ScriptedLlm llm = new ScriptedLlm(new LlmException(LlmException.Kind.REFUSED, "no"));
        assertThatThrownBy(() -> new StructuredAi(llm, new SimpleMeterRegistry()).generate(REQUEST, Answer.class, StructuredAiTest::mustBeHello))
                .isInstanceOf(BadRequestException.class);
        assertThat(llm.requests).hasSize(1);
    }

    @Test
    void aProviderFailureIsA502AndNotRetried() {
        ScriptedLlm llm = new ScriptedLlm(new LlmException(LlmException.Kind.FAILED, "down"));
        assertThatThrownBy(() -> new StructuredAi(llm, new SimpleMeterRegistry()).generate(REQUEST, Answer.class, StructuredAiTest::mustBeHello))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageNotContaining("down");
        assertThat(llm.requests).hasSize(1);
    }

    @Test
    void withoutAProviderItIsA503() {
        assertThatThrownBy(() -> new StructuredAi(new DisabledLlmClient(), new SimpleMeterRegistry())
                .generate(REQUEST, Answer.class, StructuredAiTest::mustBeHello))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
