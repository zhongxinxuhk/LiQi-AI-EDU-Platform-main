ALTER TABLE app_user_profile
    ALTER COLUMN school_name TYPE TEXT,
    ALTER COLUMN college_name TYPE TEXT,
    ALTER COLUMN major_name TYPE TEXT;

ALTER TABLE external_identity_profile
    ALTER COLUMN school_name TYPE TEXT,
    ALTER COLUMN college_name TYPE TEXT,
    ALTER COLUMN major_name TYPE TEXT;
