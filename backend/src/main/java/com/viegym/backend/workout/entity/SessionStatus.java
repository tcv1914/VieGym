package com.viegym.backend.workout.entity;

/** IN_PROGRESS ⇄ PAUSED → COMPLETED | DISCARDED. */
public enum SessionStatus {
    IN_PROGRESS,
    PAUSED,
    COMPLETED,
    DISCARDED;

    public boolean isActive() {
        return this == IN_PROGRESS || this == PAUSED;
    }
}
