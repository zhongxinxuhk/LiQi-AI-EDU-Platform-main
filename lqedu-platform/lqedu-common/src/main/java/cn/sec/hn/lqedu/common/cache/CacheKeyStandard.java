package cn.sec.hn.lqedu.common.cache;

/**
 * 全平台 Redis Key 统一命名标准与默认 TTL 常量（LQEDU-STD-MW-001）。
 * 严禁业务模块散写自由格式 Key，统一格式：lqedu:{domain}:{entity}:{id}。
 */
public final class CacheKeyStandard {

    public static final String PREFIX = "lqedu";

    // 标准 TTL（秒）
    public static final int TTL_GATEWAY_RATE_LIMIT_SEC = 65;
    public static final int TTL_IAM_TOKEN_VERSION_SEC = 30;
    public static final int TTL_IAM_LOGIN_LOCK_SEC = 900;
    public static final int TTL_IAM_EMAIL_CODE_SEC = 300;
    public static final int TTL_IAM_OAUTH_STATE_SEC = 600;
    public static final int TTL_IAM_ORG_SNAPSHOT_SEC = 300;
    public static final int TTL_ACADEMIC_ENROLLMENT_SEC = 120;
    public static final int TTL_LAB_LEADERBOARD_SEC = 30;
    public static final int TTL_SCHEDULER_NODE_HEARTBEAT_SEC = 15;
    public static final int TTL_MQ_IDEMPOTENCY_SEC = 86_400;

    private CacheKeyStandard() {
    }

    public static String gatewayRateLimit(String clientAndBucket, long minuteEpoch) {
        return PREFIX + ":gw:rl:" + sanitize(clientAndBucket) + ":" + minuteEpoch;
    }

    public static String iamTokenVersion(String userId) {
        return PREFIX + ":iam:tv:" + sanitize(userId);
    }

    public static String iamLoginLock(String username) {
        return PREFIX + ":iam:lock:" + sanitize(username);
    }

    public static String iamEmailCode(String scene, String email) {
        return PREFIX + ":iam:code:" + sanitize(scene) + ":" + sanitize(email);
    }

    public static String iamOAuthState(String state) {
        return PREFIX + ":iam:oauth:state:" + sanitize(state);
    }

    public static String iamOrgSnapshot(String orgCode) {
        return PREFIX + ":iam:org:" + sanitize(orgCode);
    }

    public static String academicEnrollment(String studentId, String courseCode) {
        return PREFIX + ":aca:enroll:" + sanitize(studentId) + ":" + sanitize(courseCode);
    }

    public static String labLeaderboard(String templateId) {
        return PREFIX + ":lab:lb:" + sanitize(templateId);
    }

    public static String schedulerNodeHeartbeat(String nodeId) {
        return PREFIX + ":sched:node:" + sanitize(nodeId);
    }

    public static String mqIdempotency(String eventId) {
        return PREFIX + ":mq:dedup:" + sanitize(eventId);
    }

    private static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        return raw.trim().replaceAll("\\s+", "_");
    }
}
