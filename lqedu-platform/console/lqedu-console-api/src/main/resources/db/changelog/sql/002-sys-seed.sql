INSERT OR IGNORE INTO sys_task_queue (code, concurrency, enabled, paused, updated_at)
VALUES ('default', 2, 1, 0, datetime('now'));

INSERT OR IGNORE INTO sys_task_queue (code, concurrency, enabled, paused, updated_at)
VALUES ('migration', 1, 1, 0, datetime('now'));

INSERT OR IGNORE INTO sys_task_queue (code, concurrency, enabled, paused, updated_at)
VALUES ('probe', 4, 1, 0, datetime('now'));

INSERT OR IGNORE INTO sys_setting (key, value, updated_at)
VALUES ('schema.version', '1', datetime('now'));
