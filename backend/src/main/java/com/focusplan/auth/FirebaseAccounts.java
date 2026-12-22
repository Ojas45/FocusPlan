package com.focusplan.auth;

import com.focusplan.auth.FirebaseTokens.FirebaseIdentity;
import com.focusplan.common.error.ConflictException;
import com.focusplan.user.User;
import com.focusplan.user.UserRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finds, links or creates the FocusPlan account behind a verified Firebase sign-in. */
@Service
public class FirebaseAccounts {

    static final String LOG_IN_AS_BEFORE = "This email already has a FocusPlan account. Log in the way you did before.";

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final Clock clock;

    public FirebaseAccounts(UserRepository users, RefreshTokenRepository refreshTokens, Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    @Transactional
    public User accountFor(FirebaseIdentity identity, String timezone) {
        return users.findByFirebaseUid(identity.uid())
                .or(() -> users.findByEmail(identity.email()).map(user -> link(user, identity)))
                .orElseGet(() -> users.saveAndFlush(
                        User.fromFirebase(identity.email(), identity.uid(), timezone, clock.instant())));
    }

    /**
     * An account from before Firebase never proved its email, so its password may be a stranger's: once Google says
     * who owns the mailbox, the old password and sessions stop working. A clicked confirmation link isn't enough to
     * link: an attacker could sign up with the address and wait for the owner to click it.
     */
    private User link(User user, FirebaseIdentity identity) {
        if (!identity.googleOwned()) {
            throw new ConflictException(LOG_IN_AS_BEFORE);
        }
        user.moveToFirebase(identity.uid(), clock.instant());
        refreshTokens.revokeAllActiveForUser(user.getId(), clock.instant());
        return user;
    }
}
