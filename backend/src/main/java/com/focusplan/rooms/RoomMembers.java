package com.focusplan.rooms;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Who is in which room. Plain SQL: a join table with a composite key needs no entity. */
@Repository
public class RoomMembers {

    /** A member with what others in the room may see: a name derived from the email, never the email. */
    public record Member(UUID userId, String name, Instant joinedAt) {}

    /** One of a user's rooms, for the room list. */
    public record Membership(UUID roomId, String name, UUID ownerId, int memberCount, Instant joinedAt) {}

    public record RoomZone(UUID roomId, ZoneId zone) {}

    private final JdbcClient jdbc;

    public RoomMembers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** True if the user was added, false if they were already a member. */
    public boolean add(UUID roomId, UUID userId, Instant now) {
        return jdbc.sql("""
                INSERT INTO room_members (room_id, user_id, joined_at) VALUES (:room, :user, :now)
                ON CONFLICT DO NOTHING
                """).param("room", roomId).param("user", userId).param("now", java.sql.Timestamp.from(now))
                .update() == 1;
    }

    public boolean remove(UUID roomId, UUID userId) {
        return jdbc.sql("DELETE FROM room_members WHERE room_id = :room AND user_id = :user")
                .param("room", roomId).param("user", userId).update() == 1;
    }

    public boolean isMember(UUID roomId, UUID userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM room_members WHERE room_id = :room AND user_id = :user)")
                .param("room", roomId).param("user", userId).query(Boolean.class).single();
    }

    public int count(UUID roomId) {
        return jdbc.sql("SELECT COUNT(*) FROM room_members WHERE room_id = :room")
                .param("room", roomId).query(Integer.class).single();
    }

    public int roomCountOf(UUID userId) {
        return jdbc.sql("SELECT COUNT(*) FROM room_members WHERE user_id = :user")
                .param("user", userId).query(Integer.class).single();
    }

    /** Members, longest-standing first. */
    public List<Member> list(UUID roomId) {
        return jdbc.sql("""
                SELECT m.user_id, u.email, m.joined_at
                  FROM room_members m JOIN users u ON u.id = m.user_id
                 WHERE m.room_id = :room
                 ORDER BY m.joined_at, m.user_id
                """).param("room", roomId)
                .query((rs, i) -> new Member(rs.getObject("user_id", UUID.class), displayName(rs.getString("email")),
                        rs.getTimestamp("joined_at").toInstant()))
                .list();
    }

    /** The member who has been in the room longest, other than {@code excluding}: the next owner. */
    public Optional<UUID> longestStandingExcept(UUID roomId, UUID excluding) {
        return jdbc.sql("""
                SELECT user_id FROM room_members WHERE room_id = :room AND user_id <> :user
                 ORDER BY joined_at, user_id LIMIT 1
                """).param("room", roomId).param("user", excluding).query(UUID.class).optional();
    }

    public List<Membership> roomsOf(UUID userId) {
        return jdbc.sql("""
                SELECT r.id, r.name, r.owner_id, m.joined_at,
                       (SELECT COUNT(*) FROM room_members c WHERE c.room_id = r.id) AS member_count
                  FROM room_members m JOIN rooms r ON r.id = m.room_id
                 WHERE m.user_id = :user
                 ORDER BY m.joined_at DESC
                """).param("user", userId)
                .query((rs, i) -> new Membership(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getObject("owner_id", UUID.class), rs.getInt("member_count"),
                        rs.getTimestamp("joined_at").toInstant()))
                .list();
    }

    /** Ids and time zones of the rooms a user is in (for presence and leaderboard fan-out). */
    public List<RoomZone> zonesOf(UUID userId) {
        return jdbc.sql("""
                SELECT r.id, r.timezone FROM room_members m JOIN rooms r ON r.id = m.room_id WHERE m.user_id = :user
                """).param("user", userId)
                .query((rs, i) -> new RoomZone(rs.getObject("id", UUID.class), ZoneId.of(rs.getString("timezone"))))
                .list();
    }

    /**
     * What room-mates see instead of the email: its part before the @ ("ada.l@example.com" → "ada.l").
     * Emails are never sent to other members.
     */
    static String displayName(String email) {
        int at = email.indexOf('@');
        String local = at > 0 ? email.substring(0, at) : email;
        return local.length() > 40 ? local.substring(0, 40) : local;
    }
}
