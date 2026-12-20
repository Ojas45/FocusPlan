package com.focusplan.rooms;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Invite codes: 8 characters from an alphabet without look-alikes (no 0/O, 1/I/L), so they survive
 * being read aloud or retyped. 31^8 ≈ 8.5 × 10^11 codes, and join attempts are rate-limited per user.
 */
final class InviteCodes {

    static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    static final int LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private InviteCodes() {}

    static String generate() {
        StringBuilder code = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    /** Accepts what people paste: any case, spaces or dashes ("abcd-efgh" → "ABCDEFGH"). */
    static String normalize(String input) {
        return input == null ? "" : input.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}
