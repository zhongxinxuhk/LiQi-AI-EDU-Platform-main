package cn.sec.hn.lqedu.alert;

/** 汇总计数的原始行；由 {@link AlertRepository#summary()} 查询得到。 */
public record AlertSummaryRecord(
        long critical,
        long warning,
        long info,
        long active,
        long acknowledged,
        long resolved
) {
}
