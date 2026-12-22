package com.focusplan.user;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** {@code email} must already be normalized (see {@link EmailNormalizer}). */
    Optional<User> findByEmail(String email);

    Optional<User> findByFirebaseUid(String firebaseUid);

    boolean existsByEmail(String email);

    @Query("select u.timezone from User u where u.id = :id")
    Optional<String> findTimezoneById(UUID id);

    @Query("select distinct u.timezone from User u")
    java.util.List<String> findDistinctTimezones();
}
