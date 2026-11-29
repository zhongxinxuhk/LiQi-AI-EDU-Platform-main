ALTER TABLE iam_smtp_mail_config
    ADD COLUMN IF NOT EXISTS purposes VARCHAR(255);
