package com.focusplan.telegram;

/** A failed call to Telegram. Its message never holds the request URL, because the URL contains the bot token. */
public class TelegramException extends RuntimeException {

    private final int status;

    /** @param status Telegram's HTTP status, or 0 if it couldn't be reached */
    public TelegramException(int status, String message) {
        super(message);
        this.status = status;
    }

    /** The person blocked the bot or deleted their account, so there is no one to write to any more. */
    public boolean chatGone() {
        return status == 403;
    }

    /** The bot token is wrong or was revoked; trying again won't help. */
    public boolean badToken() {
        return status == 401 || status == 404;
    }
}
