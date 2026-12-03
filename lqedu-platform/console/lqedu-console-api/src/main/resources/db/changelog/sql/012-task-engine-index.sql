-- 任务引擎：租约恢复与 SSE 断线续传的查询索引
CREATE INDEX IF NOT EXISTS ix_task_lease ON sys_task(state, lease_until);
CREATE INDEX IF NOT EXISTS ix_task_event_at ON sys_task_event(at);
