package com.focusplan.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.focusplan.ai.LlmClient;
import com.focusplan.ai.LlmRequest;
import com.focusplan.ai.chat.ChatDtos.ActionStatus;
import com.focusplan.ai.chat.ChatDtos.ActionType;
import com.focusplan.ai.chat.ChatDtos.ChatSummary;
import com.focusplan.ai.chat.ChatDtos.ChatView;
import com.focusplan.ai.chat.ChatDtos.MessageView;
import com.focusplan.ai.chat.ChatDtos.SendResponse;
import com.focusplan.planner.BlockKind;
import com.focusplan.planner.PlannerDtos.GoalResponse;
import com.focusplan.planner.PlannerDtos.TaskResponse;
import com.focusplan.planner.PlannerDtos.TimeBlockResponse;
import com.focusplan.planner.TaskPriority;
import com.focusplan.planner.TaskStatus;
import com.focusplan.support.IntegrationTest;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@TestPropertySource(properties = {"app.ai.daily-limit=3", "app.ai.chat-daily-limit=4"})
class ChatIntegrationTests extends IntegrationTest {

    @MockitoBean
    LlmClient llm;

    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);

    @BeforeEach
    void providerIsUp() {
        reset(llm);
        when(llm.isAvailable()).thenReturn(true);
    }

    /** {"reply": ..., "actions": [...]} with every unset action field null. */
    private static String answer(String reply, Map<?, ?>... actions) {
        StringBuilder json = new StringBuilder("{\"reply\":\"").append(reply).append("\",\"actions\":[");
        for (int i = 0; i < actions.length; i++) {
            if (i > 0) json.append(',');
            Map<Object, Object> a = new HashMap<>();
            for (String f : List.of("task", "title", "date", "start", "end", "minutes", "priority", "deadline", "goal", "kind")) {
                a.put(f, null);
            }
            a.putAll(actions[i]);
            json.append('{');
            int n = 0;
            for (var e : a.entrySet()) {
                if (n++ > 0) json.append(',');
                json.append('"').append(e.getKey()).append("\":");
                Object v = e.getValue();
                json.append(v == null ? "null" : v instanceof Number ? v.toString() : "\"" + v + "\"");
            }
            json.append('}');
        }
        return json.append("]}").toString();
    }

    private TaskResponse task(TestUser user, String title, LocalDate date, String notes) {
        Map<String, Object> body = new HashMap<>(Map.of("title", title, "plannedDate", date.toString(),
                "estimatedMinutes", 30));
        if (notes != null) body.put("notes", notes);
        return post(user, "/api/v1/tasks", body).expectStatus().isCreated().expectBody(TaskResponse.class)
                .returnResult().getResponseBody();
    }

    private SendResponse send(TestUser user, UUID chatId, String message) {
        Map<String, Object> body = new HashMap<>(Map.of("message", message));
        if (chatId != null) body.put("chatId", chatId);
        return post(user, "/api/v1/ai/chat", body).expectStatus().isOk().expectBody(SendResponse.class)
                .returnResult().getResponseBody();
    }

    private MessageView act(TestUser user, SendResponse sent, int index, String what) {
        return post(user, "/api/v1/ai/chats/" + sent.chat().id() + "/messages/" + sent.reply().id() + "/actions/"
                + index + "/" + what, null).expectStatus().isOk().expectBody(MessageView.class)
                .returnResult().getResponseBody();
    }

    private List<TaskResponse> tasks(TestUser user) {
        return get(user, "/api/v1/tasks?from=" + today + "&to=" + today.plusDays(10)).expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<TaskResponse>>() {}).returnResult().getResponseBody();
    }

    @Test
    void answersFromTheUsersPlannerWithoutNotesOrEmailAndSavesTheChat() {
        TestUser ada = newUser();
        GoalResponse goal = post(ada, "/api/v1/goals", Map.of("title", "Thesis", "color", "sage"))
                .expectStatus().isCreated().expectBody(GoalResponse.class).returnResult().getResponseBody();
        post(ada, "/api/v1/tasks", Map.of("title", "Write chapter 2", "plannedDate", today.plusDays(1).toString(),
                "estimatedMinutes", 90, "goalId", goal.id(), "notes", "secret notes")).expectStatus().isCreated();
        when(llm.generateJson(any())).thenReturn(answer("Tomorrow you have Write chapter 2, about 1h 30m."));

        SendResponse sent = send(ada, null, "What's on tomorrow?");

        assertThat(sent.reply().content()).isEqualTo("Tomorrow you have Write chapter 2, about 1h 30m.");
        assertThat(sent.reply().actions()).isEmpty();
        assertThat(sent.chat().title()).isEqualTo("What's on tomorrow?");
        assertThat(sent.messagesLeftToday()).isEqualTo(3);

        ArgumentCaptor<LlmRequest> request = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llm).generateJson(request.capture());
        assertThat(request.getValue().prompt())
                .contains("<message>\nWhat's on tomorrow?\n</message>")
                .contains("G1 | Thesis")
                .contains("T1 | " + today.plusDays(1)).contains("| 1h 30m | MEDIUM | no deadline | G1 | Write chapter 2")
.contains("Today at a glance: 0 tasks still to do")
                .doesNotContain("secret notes").doesNotContain(ada.email()).doesNotContain("<history>");

        List<ChatSummary> list = get(ada, "/api/v1/ai/chats").expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<ChatSummary>>() {}).returnResult().getResponseBody();
        assertThat(list).extracting(ChatSummary::id).containsExactly(sent.chat().id());
        ChatView chat = get(ada, "/api/v1/ai/chats/" + sent.chat().id()).expectStatus().isOk()
                .expectBody(ChatView.class).returnResult().getResponseBody();
        assertThat(chat.messages()).extracting(MessageView::content)
                .containsExactly("What's on tomorrow?", "Tomorrow you have Write chapter 2, about 1h 30m.");
        get(ada, "/api/v1/ai/status").expectStatus().isOk().expectBody()
                .jsonPath("$.chatMessagesLeftToday").isEqualTo(3)
                .jsonPath("$.requestsLeftToday").isEqualTo(3);
    }

    @Test
    void suggestedChangesHappenOnlyWhenApplied() {
        TestUser ada = newUser();
        TaskResponse report = task(ada, "Submit lab report", today, null);
        TaskResponse reading = task(ada, "Read chapter 4", today, null);
        LocalDate tomorrow = today.plusDays(1);
        when(llm.generateJson(any())).thenReturn(answer("Here is a lighter plan.",
                Map.of("type", "UPDATE_TASK", "task", "T1", "date", tomorrow.toString(), "priority", "HIGH"),
                Map.of("type", "CREATE_TASK", "title", "Outline chapter 5", "date", tomorrow.toString(), "minutes", 45),
                Map.of("type", "COMPLETE_TASK", "task", "T2"),
                Map.of("type", "ADD_BLOCK", "title", "Lecture", "date", tomorrow.toString(), "start", "10:00",
                        "end", "12:00", "kind", "BUSY"),
                Map.of("type", "PLAN_WEEK")));

        SendResponse sent = send(ada, null, "Move my lab report to tomorrow and plan my week");

        assertThat(sent.reply().actions()).extracting(ChatDtos.ChatAction::type).containsExactly(
                ActionType.UPDATE_TASK, ActionType.CREATE_TASK, ActionType.COMPLETE_TASK, ActionType.ADD_BLOCK,
                ActionType.PLAN_WEEK);
        assertThat(sent.reply().actions()).allSatisfy(a -> assertThat(a.status()).isEqualTo(ActionStatus.PROPOSED));
        assertThat(sent.reply().actions().getFirst().summary())
                .startsWith("\u201cSubmit lab report\u201d: move to ").endsWith(", High priority");
        assertThat(sent.reply().actions().getFirst().taskId()).isEqualTo(report.id());
        assertThat(tasks(ada)).as("nothing changed yet").extracting(TaskResponse::plannedDate).containsOnly(today);

        MessageView after = act(ada, sent, 0, "apply");
        assertThat(after.actions().getFirst().status()).isEqualTo(ActionStatus.APPLIED);
        act(ada, sent, 1, "apply");
        act(ada, sent, 2, "apply");
        act(ada, sent, 3, "apply");
        MessageView planned = act(ada, sent, 4, "apply");
        assertThat(planned.actions().get(4).result()).startsWith("Planned ");

        List<TaskResponse> now = tasks(ada);
        assertThat(now).filteredOn(t -> t.id().equals(report.id())).singleElement().satisfies(t -> {
            assertThat(t.plannedDate()).isEqualTo(tomorrow);
            assertThat(t.priority()).isEqualTo(TaskPriority.HIGH);
            assertThat(t.estimatedMinutes()).as("unchanged").isEqualTo(30);
        });
        assertThat(now).filteredOn(t -> t.id().equals(reading.id())).singleElement()
                .extracting(TaskResponse::status).isEqualTo(TaskStatus.DONE);
        assertThat(now).extracting(TaskResponse::title).contains("Outline chapter 5");
        List<TimeBlockResponse> blocks = get(ada, "/api/v1/time-blocks?from=" + today + "&to=" + today.plusDays(7))
                .expectStatus().isOk().expectBody(new ParameterizedTypeReference<List<TimeBlockResponse>>() {})
                .returnResult().getResponseBody();
        assertThat(blocks).filteredOn(b -> b.kind() == BlockKind.BUSY).singleElement()
                .extracting(TimeBlockResponse::title).isEqualTo("Lecture");

        post(ada, "/api/v1/ai/chats/" + sent.chat().id() + "/messages/" + sent.reply().id() + "/actions/0/apply", null)
                .expectStatus().isEqualTo(409);
        post(ada, "/api/v1/ai/chats/" + sent.chat().id() + "/messages/" + sent.reply().id() + "/actions/9/apply", null)
                .expectStatus().isNotFound();
    }

    @Test
    void theNextMessageCarriesTheHistoryWithWhatWasAppliedOrDismissed() {
        TestUser ada = newUser();
        when(llm.generateJson(any())).thenReturn(
                answer("Two ideas.",
                        Map.of("type", "CREATE_TASK", "title", "Draft intro", "date", today.toString()),
                        Map.of("type", "CREATE_TASK", "title", "Find sources", "date", today.toString())),
                answer("Done deal."));
        SendResponse first = send(ada, null, "Help me start my essay");
        act(ada, first, 0, "apply");
        act(ada, first, 1, "dismiss");

        send(ada, first.chat().id(), "Thanks");

        ArgumentCaptor<LlmRequest> request = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llm, times(2)).generateJson(request.capture());
        assertThat(request.getAllValues().get(1).prompt())
                .contains("<history>\n<user>\nHelp me start my essay\n</user>\n<assistant>\nTwo ideas.")
                .contains("Draft intro").contains("\u2014 applied]")
                .contains("Find sources").contains("\u2014 dismissed]")
                .contains("T1 | " + today).contains("Draft intro")
                .contains("<message>\nThanks\n</message>");
    }

    @Test
    void anAnswerWithAnUnknownTaskIsRetriedWithTheProblem() {
        TestUser ada = newUser();
        task(ada, "Only task", today, null);
        when(llm.generateJson(any())).thenReturn(
                answer("Moved.", Map.of("type", "UPDATE_TASK", "task", "T7", "date", today.toString())),
                answer("Suggested a move.", Map.of("type", "UPDATE_TASK", "task", "T1", "minutes", 50)));

        SendResponse sent = send(ada, null, "Change my task");

        assertThat(sent.reply().actions()).singleElement().satisfies(a -> assertThat(a.minutes()).isEqualTo(50));
        ArgumentCaptor<LlmRequest> request = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llm, times(2)).generateJson(request.capture());
        assertThat(request.getAllValues().get(1).prompt()).contains("T7 isn't one");
    }

    @Test
    void chatsArePrivateAndCanBeDeleted() {
        TestUser ada = newUser();
        TestUser bob = newUser();
        when(llm.generateJson(any())).thenReturn(answer("Hi.",
                Map.of("type", "CREATE_TASK", "title", "Plan", "date", today.toString())));
        SendResponse sent = send(ada, null, "Hello");

        get(bob, "/api/v1/ai/chats/" + sent.chat().id()).expectStatus().isNotFound();
        post(bob, "/api/v1/ai/chat", Map.of("chatId", sent.chat().id(), "message", "hi")).expectStatus().isNotFound();
        post(bob, "/api/v1/ai/chats/" + sent.chat().id() + "/messages/" + sent.reply().id() + "/actions/0/apply", null)
                .expectStatus().isNotFound();
        delete(bob, "/api/v1/ai/chats/" + sent.chat().id()).expectStatus().isNotFound();

        delete(ada, "/api/v1/ai/chats/" + sent.chat().id()).expectStatus().isNoContent();
        get(ada, "/api/v1/ai/chats/" + sent.chat().id()).expectStatus().isNotFound();
    }

    @Test
    void chatHasItsOwnDailyLimitAndFailuresAreRefunded() {
        TestUser ada = newUser();
        when(llm.generateJson(any())).thenReturn("nope", "still nope");
        post(ada, "/api/v1/ai/chat", Map.of("message", "Hi")).expectStatus().isEqualTo(502);
        get(ada, "/api/v1/ai/chats").expectStatus().isOk().expectBody().jsonPath("$.length()").isEqualTo(0);

        when(llm.generateJson(any())).thenReturn(answer("Hello!"));
        for (int i = 0; i < 4; i++) send(ada, null, "Hi " + i);
        post(ada, "/api/v1/ai/chat", Map.of("message", "One more")).expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After");
        get(ada, "/api/v1/ai/status").expectStatus().isOk().expectBody()
                .jsonPath("$.chatMessagesLeftToday").isEqualTo(0)
                .jsonPath("$.requestsLeftToday").isEqualTo(3);
    }

    @Test
    void validationAndAvailability() {
        TestUser ada = newUser();
        post(ada, "/api/v1/ai/chat", Map.of("message", " ")).expectStatus().isBadRequest();
        post(ada, "/api/v1/ai/chat", Map.of("message", "x".repeat(2001))).expectStatus().isBadRequest();
        when(llm.isAvailable()).thenReturn(false);
        post(ada, "/api/v1/ai/chat", Map.of("message", "Hi")).expectStatus().isEqualTo(503);
        rest.get().uri("/api/v1/ai/chats").exchange().expectStatus().isUnauthorized();
    }
}
