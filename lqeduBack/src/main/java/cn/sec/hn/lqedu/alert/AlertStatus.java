package cn.sec.hn.lqedu.alert;

/**
 * 告警状态；取值与 `sys_alert.status` 的 CHECK 约束一致。
 *
 * <p>状态流转：ACTIVE →（管理员确认）ACKNOWLEDGED →（监控源恢复）RESOLVED。
 * 确认动作只允许发生在 ACTIVE 上，其余状态保持幂等 / 拒绝。
 */
public enum AlertStatus {
    ACTIVE,
    ACKNOWLEDGED,
    RESOLVED
}
