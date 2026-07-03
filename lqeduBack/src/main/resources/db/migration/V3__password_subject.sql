ALTER TABLE app_user
    ADD COLUMN IF NOT EXISTS password_subject VARCHAR(160);

UPDATE app_user
   SET password_subject = username
 WHERE password_hash IS NOT NULL
   AND password_algo = 'SM3-HARDENED-BCRYPT-V1'
   AND password_subject IS NULL;
