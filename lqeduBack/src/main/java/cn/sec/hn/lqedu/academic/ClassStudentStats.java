package cn.sec.hn.lqedu.academic;

public record ClassStudentStats(
        long memberCount,
        long pendingCount,
        long activeAccounts,
        long frozenAccounts,
        long neverLoggedIn
) {
}