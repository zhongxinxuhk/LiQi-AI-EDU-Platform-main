package cn.sec.hn.lqedu.alert;

/** 告警级别；取值与 `sys_alert.severity` 的 CHECK 约束一致。 */
public enum AlertSeverity {
    CRITICAL,
    WARNING,
    INFO
}
