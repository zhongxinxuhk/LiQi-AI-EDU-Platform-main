DO $$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM information_schema.columns
         WHERE table_schema = current_schema()
           AND table_name = 'app_user_profile'
           AND column_name = 'student_number'
    ) AND NOT EXISTS (
        SELECT 1
          FROM information_schema.columns
         WHERE table_schema = current_schema()
           AND table_name = 'app_user_profile'
           AND column_name = 'identity_number'
    ) THEN
        ALTER TABLE app_user_profile RENAME COLUMN student_number TO identity_number;
    END IF;
END $$;

ALTER TABLE app_user_profile
    ADD COLUMN IF NOT EXISTS identity_number VARCHAR(120),
    ADD COLUMN IF NOT EXISTS school_name VARCHAR(160),
    ADD COLUMN IF NOT EXISTS college_name VARCHAR(160),
    ADD COLUMN IF NOT EXISTS major_name VARCHAR(160),
    ADD COLUMN IF NOT EXISTS active_identity_id VARCHAR(120) NOT NULL DEFAULT 'profile';

CREATE TABLE IF NOT EXISTS external_identity_profile (
    identity_id UUID PRIMARY KEY REFERENCES external_identity(id) ON DELETE CASCADE,
    identity_number VARCHAR(120),
    school_name VARCHAR(160),
    college_name VARCHAR(160),
    major_name VARCHAR(160),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
