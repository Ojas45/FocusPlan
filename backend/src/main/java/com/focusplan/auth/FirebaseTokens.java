package com.focusplan.auth;

import com.focusplan.common.error.ForbiddenException;
import com.focusplan.common.error.ServiceUnavailableException;
import com.focusplan.common.error.UnauthorizedException;
import com.focusplan.user.EmailNormalizer;
import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Checks the ID token Firebase gives the browser after a sign-in: signed by Google, unexpired, for our project, and
 * with a verified email. Needs only the project id, no service account. Off while {@code app.firebase} is blank.
 */
@Component
public class FirebaseTokens {

    /**
     * @param googleOwned Google signed this person in to a Gmail address, so it knows the mailbox is theirs today
     * @param signedInAt  when they last actually signed in; refreshing a token doesn't change it
     */
    public record FirebaseIdentity(String uid, String email, boolean googleOwned, Instant signedInAt) {}

    static final String INVALID = "That sign-in didn't work. Please try again.";
    static final String UNVERIFIED = "Confirm your email first, using the link we sent you.";
    private static final String KEYS =
            "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

    private final String projectId;
    private final String apiKey;
    private final JwtDecoder decoder;

    @Autowired
    public FirebaseTokens(@Value("${app.firebase.project-id}") String projectId,
            @Value("${app.firebase.api-key}") String apiKey) {
        // Google's keys are fetched on first use and cached. The default validator checks the expiry.
        this(projectId, apiKey, NimbusJwtDecoder.withJwkSetUri(KEYS).build());
    }

    FirebaseTokens(String projectId, String apiKey, JwtDecoder decoder) {
        this.projectId = projectId.strip();
        this.apiKey = apiKey.strip();
        this.decoder = decoder;
        if (this.projectId.isEmpty() != this.apiKey.isEmpty()) {
            throw new IllegalStateException("Set both FIREBASE_PROJECT_ID and FIREBASE_API_KEY, or neither");
        }
    }

    public boolean enabled() {
        return !projectId.isEmpty();
    }

    public String projectId() {
        return projectId;
    }

    /** Public by design: it names the project to Firebase and grants nothing by itself. */
    public String apiKey() {
        return apiKey;
    }

    public FirebaseIdentity verify(String idToken) {
        if (!enabled()) {
            throw new ServiceUnavailableException("This sign-in isn't set up");
        }
        Jwt token;
        try {
            token = decoder.decode(idToken);
        } catch (BadJwtException e) {
            throw new UnauthorizedException(INVALID);
        } catch (JwtException e) {
            throw new ServiceUnavailableException("We couldn't check that sign-in just now. Please try again in a minute.");
        }
        String email = token.getClaimAsString("email");
        Instant signedInAt = token.getClaimAsInstant("auth_time");
        boolean ok = ("https://securetoken.google.com/" + projectId).equals(token.getClaimAsString("iss"))
                && token.getAudience() != null && token.getAudience().contains(projectId)
                && token.getSubject() != null && !token.getSubject().isBlank() && token.getSubject().length() <= 128
                && email != null && !email.isBlank() && email.length() <= 254
                && signedInAt != null;
        if (!ok) {
            throw new UnauthorizedException(INVALID);
        }
        if (!Boolean.TRUE.equals(token.getClaimAsBoolean("email_verified"))) {
            throw new ForbiddenException(UNVERIFIED);
        }
        String normalized = EmailNormalizer.normalize(email);
        Map<String, Object> firebase = token.getClaimAsMap("firebase");
        boolean googleOwned = firebase != null && "google.com".equals(firebase.get("sign_in_provider"))
                && normalized.endsWith("@gmail.com");
        return new FirebaseIdentity(token.getSubject(), normalized, googleOwned, signedInAt);
    }
}
