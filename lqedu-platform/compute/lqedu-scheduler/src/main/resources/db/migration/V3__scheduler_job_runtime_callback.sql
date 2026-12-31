-- P6 串联：调度器作业运行态回调字段（实例 ID 与工作区代理地址）[TD-6.5 / ACR-25]
ALTER TABLE sched.job ADD COLUMN instance_id VARCHAR(200);
ALTER TABLE sched.job ADD COLUMN workspace_url TEXT;
