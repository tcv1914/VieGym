-- Đợt 6 (docs/54 D4–D6): Trung tâm thông báo in-app/local. Không push server (P2).
-- database.md §9.2 + payload JSONB (deep link) + dedupe_key để sinh nhắc lười idempotent.

CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type VARCHAR(30) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    scheduled_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ,
    read_at TIMESTAMPTZ,
    source_type VARCHAR(50),
    source_id UUID,
    payload JSONB,
    dedupe_key VARCHAR(200) NOT NULL,
    deleted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT notifications_dedupe_key UNIQUE (user_id, dedupe_key),
    CONSTRAINT notifications_type_check CHECK (type IN ('WORKOUT_REMINDER', 'HYDRATION', 'PROGRESS', 'SYSTEM')),
    CONSTRAINT notifications_status_check CHECK (status IN ('SCHEDULED', 'SENT', 'READ', 'FAILED', 'CANCELLED'))
);
CREATE INDEX notifications_user_scheduled_idx ON notifications (user_id, scheduled_at DESC, id) WHERE deleted_at IS NULL;
CREATE INDEX notifications_user_unread_idx ON notifications (user_id) WHERE deleted_at IS NULL AND status = 'SENT';

CREATE TABLE notification_preferences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    workout_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    meal_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    weight_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    recommendation_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    weekly_review_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    quiet_hours_start TIME NOT NULL DEFAULT '22:00',
    quiet_hours_end TIME NOT NULL DEFAULT '07:00',
    timezone VARCHAR(50) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
