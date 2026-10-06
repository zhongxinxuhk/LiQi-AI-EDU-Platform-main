package cn.sec.hn.lqedu.exam;

/**
 * 学生视角的考试状态（与前端 4 个筛选标签一一对应，见《第 4 期业务规则确认单》A5）。
 *
 * <p>由「时间窗 + 本人提交」推导，在 SQL 里一次算清：未到开考时间 = {@code UPCOMING}；
 * 窗口内未交 = {@code IN_PROGRESS}；已交未判分 = {@code GRADING}；已判分（或窗口已过未交）
 * = {@code COMPLETED}。
 */
public enum StudentExamStatus {
    UPCOMING,
    IN_PROGRESS,
    GRADING,
    COMPLETED
}
