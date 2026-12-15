package com.viegym.backend.workout.entity;

/** Tối đa một ACTIVE/user; ARCHIVED chỉ qua DELETE (kèm deleted_at). */
public enum ProgramStatus {
    ACTIVE,
    INACTIVE,
    ARCHIVED
}
