package com.focusplan.planner;

public enum BlockKind {
    /** Time set aside for a task. */
    PLAN,
    /** Unavailable: meetings, classes, commitments. The scheduler never places work here. */
    BUSY,
    /** When the user likes to focus. The scheduler fills these first. */
    PREFERRED
}
