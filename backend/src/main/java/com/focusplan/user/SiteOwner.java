package com.focusplan.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** The one person who runs this site ({@code OWNER_EMAIL}), and so may read the feedback. Blank = nobody. */
@Component
public class SiteOwner {

    private final String email;

    public SiteOwner(@Value("${app.owner-email:}") String email) {
        this.email = EmailNormalizer.normalize(email);
    }

    /** @param userEmail an account's stored email, already normalized */
    public boolean is(String userEmail) {
        return !email.isEmpty() && email.equals(userEmail);
    }
}
