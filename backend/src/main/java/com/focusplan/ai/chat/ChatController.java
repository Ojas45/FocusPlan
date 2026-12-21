package com.focusplan.ai.chat;

import com.focusplan.ai.chat.ChatDtos.ChatSummary;
import com.focusplan.ai.chat.ChatDtos.ChatView;
import com.focusplan.ai.chat.ChatDtos.MessageView;
import com.focusplan.ai.chat.ChatDtos.SendRequest;
import com.focusplan.ai.chat.ChatDtos.SendResponse;
import com.focusplan.common.security.CurrentUserId;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
public class ChatController {

    private final ChatService chats;

    public ChatController(ChatService chats) {
        this.chats = chats;
    }

    @GetMapping("/chats")
    public List<ChatSummary> list(@CurrentUserId UUID userId) {
        return chats.list(userId);
    }

    @GetMapping("/chats/{chatId}")
    public ChatView get(@CurrentUserId UUID userId, @PathVariable UUID chatId) {
        return chats.get(userId, chatId);
    }

    @DeleteMapping("/chats/{chatId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@CurrentUserId UUID userId, @PathVariable UUID chatId) {
        chats.delete(userId, chatId);
    }

    /** Sends a message (starting a chat when {@code chatId} is null) and returns the assistant's reply. */
    @PostMapping("/chat")
    public SendResponse send(@CurrentUserId UUID userId, @Valid @RequestBody SendRequest request) {
        return chats.send(userId, request);
    }

    @PostMapping("/chats/{chatId}/messages/{messageId}/actions/{index}/apply")
    public MessageView apply(@CurrentUserId UUID userId, @PathVariable UUID chatId, @PathVariable UUID messageId,
            @PathVariable int index) {
        return chats.apply(userId, chatId, messageId, index);
    }

    @PostMapping("/chats/{chatId}/messages/{messageId}/actions/{index}/dismiss")
    public MessageView dismiss(@CurrentUserId UUID userId, @PathVariable UUID chatId, @PathVariable UUID messageId,
            @PathVariable int index) {
        return chats.dismiss(userId, chatId, messageId, index);
    }
}
