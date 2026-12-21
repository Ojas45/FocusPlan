package com.focusplan.ai.chat;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.focusplan.planner.BlockKind;
import com.focusplan.planner.TaskPriority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Request and response bodies for the assistant chat. */
public final class ChatDtos {

    private ChatDtos() {}

    public enum Role { USER, ASSISTANT }

    public enum ActionType { CREATE_TASK, UPDATE_TASK, COMPLETE_TASK, ADD_BLOCK, PLAN_WEEK }

    public enum ActionStatus { PROPOSED, APPLIED, DISMISSED }

    /**
     * A change the assistant suggested. Nothing happens until the user applies it. Fields a type doesn't use are
     * null; for UPDATE_TASK, null means "keep as it is".
     *
     * @param summary what applying it does, in words
     * @param result  what applying it did, when that adds something (e.g. how many blocks were planned)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ChatAction(ActionType type, String summary, UUID taskId, String title, LocalDate date,
            @JsonFormat(pattern = "HH:mm") LocalTime start, @JsonFormat(pattern = "HH:mm") LocalTime end,
            Integer minutes, TaskPriority priority, LocalDate deadline, UUID goalId, BlockKind kind,
            ActionStatus status, String result) {

        ChatAction settled(ActionStatus newStatus, String newResult) {
            return new ChatAction(type, summary, taskId, title, date, start, end, minutes, priority, deadline, goalId,
                    kind, newStatus, newResult);
        }
    }

    public record MessageView(UUID id, Role role, String content, List<ChatAction> actions, Instant createdAt) {}

    public record ChatSummary(UUID id, String title, Instant updatedAt) {}

    public record ChatView(UUID id, String title, Instant updatedAt, List<MessageView> messages) {}

    /** @param chatId the chat to continue; null starts a new one */
    public record SendRequest(UUID chatId, @NotBlank @Size(max = 2000) String message) {}

    public record SendResponse(ChatSummary chat, MessageView message, MessageView reply, int messagesLeftToday) {}

    /** The model's answer. Field names follow the JSON schema in {@link ChatService}. */
    public record ModelAnswer(String reply, List<ModelAction> actions) {}

    public record ModelAction(String type, String task, String title, String date, String start, String end,
            Integer minutes, String priority, String deadline, String goal, String kind) {}
}
