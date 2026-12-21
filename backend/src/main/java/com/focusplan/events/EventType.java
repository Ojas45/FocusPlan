package com.focusplan.events;

/** Every kind of domain event. The first three come from user actions; the last two from the progress consumer. */
public enum EventType {
    SESSION_COMPLETED,
    TASK_COMPLETED,
    TASK_MISSED,
    BADGE_EARNED,
    LEVEL_UP
}
