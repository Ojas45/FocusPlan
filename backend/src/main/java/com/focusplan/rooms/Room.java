package com.focusplan.rooms;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

@Entity
@Table(name = "rooms")
public class Room {

    @Id
    private UUID id;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "invite_code", nullable = false, unique = true, length = 16, updatable = false)
    private String inviteCode;

    @Column(nullable = false, length = 64, updatable = false)
    private String timezone;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Room() {}

    public Room(String name, UUID ownerId, String inviteCode, String timezone, Instant now) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.ownerId = ownerId;
        this.inviteCode = inviteCode;
        this.timezone = timezone;
        this.createdAt = now;
    }

    void transferTo(UUID newOwnerId) {
        this.ownerId = newOwnerId;
    }

    public boolean isOwnedBy(UUID userId) {
        return ownerId.equals(userId);
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public UUID getOwnerId() { return ownerId; }
    public String getInviteCode() { return inviteCode; }
    public ZoneId zone() { return ZoneId.of(timezone); }
    public Instant getCreatedAt() { return createdAt; }
}
