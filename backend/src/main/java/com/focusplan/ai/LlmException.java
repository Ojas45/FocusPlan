package com.focusplan.ai;

/** A provider-level failure. Not shown to clients as is; features turn it into a safe message. */
public class LlmException extends RuntimeException {

    public enum Kind {
        /** The provider couldn't be reached or returned an error. */
        FAILED,
        /** The model declined the request. */
        REFUSED,
        /** The reply hit the length limit, so the JSON is incomplete. */
        TRUNCATED
    }

    private final Kind kind;

    public LlmException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public LlmException(Kind kind, String message) {
        this(kind, message, null);
    }

    public Kind kind() {
        return kind;
    }
}
