-- 第 3 期：学习轨迹事件（个人中心「学习轨迹」的数据源）
-- 策略：只沉淀「用户真实操作产生的数据」。本迁移不写入任何种子 / 演示数据，
--       避免以假数据冒充业务数据（对应实施方案 §七.3「空数据有明确空态」）。
--
-- 设计要点：
--   1. object_type + object_id 是「弱引用」而非外键。一条事件可能指向作业、实验、
--      考试等不同类型对象，无法用单一 FK 表达；读取时按 object_type 分别 LEFT JOIN
--      取对象标题。不用 FK 是刻意的：对象被删除后事件仍应保留 —— 历史轨迹不该因为
--      源数据被清理而消失（这正是审计与「学习轨迹」需要的语义）。
--   2. 不冗余存标题 / 课程名。否则源数据改名后，轨迹里会显示过期名称。
--   3. created_at 的默认值为 NOW()，但写入方（LearningEventRepository）显式传
--      clock_timestamp()：NOW() 返回的是「事务开始时刻」，一次评分任务批量写入 N 条
--      事件会得到完全相同的 created_at，倒序排列就失去稳定次序；clock_timestamp()
--      取真实墙钟，能让批量事件也有先后。
CREATE TABLE IF NOT EXISTS edu_learning_event (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    event_type VARCHAR(48) NOT NULL,
    object_type VARCHAR(48),
    object_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 唯一读路径：个人中心按用户倒序取最近 N 条
CREATE INDEX IF NOT EXISTS idx_edu_learning_event_user_time
    ON edu_learning_event (user_id, created_at DESC);

-- 预留：按事件类型做区间统计（例如「本周提交作业数」）
CREATE INDEX IF NOT EXISTS idx_edu_learning_event_type_time
    ON edu_learning_event (event_type, created_at DESC);
