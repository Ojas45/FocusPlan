package com.focusplan.ai.chat;

import com.focusplan.ai.chat.ChatDtos.ChatAction;
import com.focusplan.ai.chat.ChatDtos.ChatSummary;
import com.focusplan.ai.chat.ChatDtos.MessageView;
import com.focusplan.ai.chat.ChatDtos.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Chats and their messages. Every lookup is scoped to the user, so others' chats are simply not found. */
@Repository
public class ChatRepository {

    /** Older chats beyond this many are deleted when a new one starts. */
    static final int MAX_CHATS = 50;

    private static final TypeReference<List<ChatAction>> ACTIONS = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final ObjectMapper json = JsonMapper.builder().build();

    public ChatRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<ChatSummary> list(UUID userId) {
        return jdbc.sql("""
                SELECT id, title, updated_at FROM chat_conversations
                 WHERE user_id = :userId ORDER BY updated_at DESC LIMIT :max""")
                .param("userId", userId).param("max", MAX_CHATS)
                .query(ChatRepository::summary).list();
    }

    Optional<ChatSummary> find(UUID userId, UUID chatId) {
        return jdbc.sql("SELECT id, title, updated_at FROM chat_conversations WHERE id = :id AND user_id = :userId")
                .param("id", chatId).param("userId", userId)
                .query(ChatRepository::summary).optional();
    }

    /** The last {@code limit} messages, oldest first. */
    List<MessageView> messages(UUID chatId, int limit) {
        return jdbc.sql("""
                SELECT * FROM (
                    SELECT id, role, content, actions, created_at, seq FROM chat_messages
                     WHERE conversation_id = :chatId ORDER BY seq DESC LIMIT :limit) recent
                 ORDER BY seq""")
                .param("chatId", chatId).param("limit", limit)
                .query(this::message).list();
    }

    int messageCount(UUID chatId) {
        return jdbc.sql("SELECT count(*) FROM chat_messages WHERE conversation_id = :chatId")
                .param("chatId", chatId).query(Integer.class).single();
    }

    void createChat(UUID userId, UUID chatId, String title, Instant now) {
        jdbc.sql("""
                INSERT INTO chat_conversations (id, user_id, title, created_at, updated_at)
                VALUES (:id, :userId, :title, :now, :now)""")
                .param("id", chatId).param("userId", userId).param("title", title).param("now", Timestamp.from(now))
                .update();
        jdbc.sql("""
                DELETE FROM chat_conversations WHERE user_id = :userId AND id NOT IN (
                    SELECT id FROM chat_conversations WHERE user_id = :userId ORDER BY updated_at DESC LIMIT :max)""")
                .param("userId", userId).param("max", MAX_CHATS).update();
    }

    void touch(UUID chatId, Instant now) {
        jdbc.sql("UPDATE chat_conversations SET updated_at = :now WHERE id = :id")
                .param("now", Timestamp.from(now)).param("id", chatId).update();
    }

    MessageView addMessage(UUID chatId, Role role, String content, List<ChatAction> actions, Instant now) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO chat_messages (id, conversation_id, role, content, actions, created_at)
                VALUES (:id, :chatId, :role, :content, :actions, :now)""")
                .param("id", id).param("chatId", chatId).param("role", role.name()).param("content", content)
                .param("actions", actions.isEmpty() ? null : json.writeValueAsString(actions))
                .param("now", Timestamp.from(now))
                .update();
        return new MessageView(id, role, content, actions, now);
    }

    /** Locks one of the user's messages for changing its actions. */
    Optional<MessageView> lockMessage(UUID userId, UUID chatId, UUID messageId) {
        return jdbc.sql("""
                SELECT m.id, m.role, m.content, m.actions, m.created_at FROM chat_messages m
                  JOIN chat_conversations c ON c.id = m.conversation_id
                 WHERE m.id = :messageId AND c.id = :chatId AND c.user_id = :userId
                   FOR UPDATE OF m""")
                .param("messageId", messageId).param("chatId", chatId).param("userId", userId)
                .query(this::message).optional();
    }

    void saveActions(UUID messageId, List<ChatAction> actions) {
        jdbc.sql("UPDATE chat_messages SET actions = :actions WHERE id = :id")
                .param("actions", json.writeValueAsString(actions)).param("id", messageId).update();
    }

    boolean delete(UUID userId, UUID chatId) {
        return jdbc.sql("DELETE FROM chat_conversations WHERE id = :id AND user_id = :userId")
                .param("id", chatId).param("userId", userId).update() == 1;
    }

    private static ChatSummary summary(ResultSet rs, int row) throws SQLException {
        return new ChatSummary(rs.getObject("id", UUID.class), rs.getString("title"),
                rs.getTimestamp("updated_at").toInstant());
    }

    private MessageView message(ResultSet rs, int row) throws SQLException {
        String actions = rs.getString("actions");
        return new MessageView(rs.getObject("id", UUID.class), Role.valueOf(rs.getString("role")),
                rs.getString("content"), actions == null ? List.of() : json.readValue(actions, ACTIONS),
                rs.getTimestamp("created_at").toInstant());
    }
}
