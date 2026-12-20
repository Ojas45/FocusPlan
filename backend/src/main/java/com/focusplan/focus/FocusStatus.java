package com.focusplan.focus;

public enum FocusStatus {
    RUNNING,
    PAUSED,
    COMPLETED,
    ABANDONED;

    public boolean isActive() {
        return this == RUNNING || this == PAUSED;
    }
}
