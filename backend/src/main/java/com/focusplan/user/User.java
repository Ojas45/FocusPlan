package com.focusplan.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Column(nullable = false, length = 254)
    private String email;

    /** Null for accounts that sign in through Firebase. */
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 64)
    private String timezone;

    @Column(name = "firebase_uid", length = 128)
    private String firebaseUid;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() {
        // for JPA
    }

    public User(String email, String passwordHash, String timezone, Instant now) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.passwordHash = passwordHash;
        this.timezone = timezone;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static User fromFirebase(String email, String firebaseUid, String timezone, Instant now) {
        User user = new User(email, null, timezone, now);
        user.firebaseUid = firebaseUid;
        return user;
    }

    /** From now on this person signs in through Firebase; the password kept here stops working. */
    public void moveToFirebase(String firebaseUid, Instant now) {
        this.firebaseUid = firebaseUid;
        this.passwordHash = null;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean hasPassword() {
        return passwordHash != null;
    }

    public String getFirebaseUid() {
        return firebaseUid;
    }

    public String getTimezone() {
        return timezone;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
