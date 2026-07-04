CREATE TABLE IF NOT EXISTS app_user_profile (
    user_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    student_number VARCHAR(120),
    school_name VARCHAR(160),
    college_name VARCHAR(160),
    major_name VARCHAR(160),
    active_identity_id VARCHAR(120) NOT NULL DEFAULT 'profile',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_app_user_profile_active_identity
    ON app_user_profile (active_identity_id);
