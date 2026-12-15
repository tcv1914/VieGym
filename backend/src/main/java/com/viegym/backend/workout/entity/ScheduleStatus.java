package com.viegym.backend.workout.entity;

/**
 * specs.md §4.2: PLANNED → COMPLETED (finish session) | MISSED (quá cutoff + grace, materialize lười) |
 * CANCELLED (hủy trước cutoff). Ba trạng thái sau là trạng thái cuối.
 */
public enum ScheduleStatus {
    PLANNED,
    COMPLETED,
    MISSED,
    CANCELLED
}
