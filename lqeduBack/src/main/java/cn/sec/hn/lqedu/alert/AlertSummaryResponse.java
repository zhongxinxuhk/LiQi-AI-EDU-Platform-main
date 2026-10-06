package cn.sec.hn.lqedu.alert;

public record AlertSummaryResponse(
        long critical,
        long warning,
        long info,
        long active,
        long acknowledged,
        long resolved
) {
}
