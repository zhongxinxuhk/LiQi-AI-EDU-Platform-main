package cn.sec.hn.lqedu.common.mq;

/**
 * 全平台 RabbitMQ 统一交换机、死信与 Routing Key 契约标准（LQEDU-STD-MW-001）。
 */
public final class MqTopologyStandard {

    public static final String EXCHANGE_EVENTS = "lqedu.events.topic";
    public static final String EXCHANGE_DLX = "lqedu.dlx.direct";
    public static final String QUEUE_DLQ = "lqedu.dlq";

    // 标准业务队列
    public static final String QUEUE_GATEWAY_TOKEN_EVICT = "q.gateway.token-evict";
    public static final String QUEUE_LAB_EVALUATION = "q.lab.evaluation";
    public static final String QUEUE_PROVISIONER_JOBS = "q.provisioner.jobs";
    public static final String QUEUE_AUDIT_EVENTS = "q.audit.events";
    public static final String QUEUE_CONSOLE_NOTIFICATIONS = "q.console.notifications";

    // 标准 Routing Key
    public static final String RK_IAM_USER_EVICTED = "iam.user.evicted";
    public static final String RK_IAM_USER_FROZEN = "iam.user.frozen";
    public static final String RK_IAM_ROLE_CHANGED = "iam.role.changed";
    public static final String RK_ACADEMIC_CLASS_ENROLLED = "academic.class.enrolled";
    public static final String RK_LAB_SUBMISSION_SUBMITTED = "lab.submission.submitted";
    public static final String RK_LAB_SUBMISSION_GRADED = "lab.submission.graded";
    public static final String RK_SCHEDULER_JOB_SUBMITTED = "scheduler.job.submitted";
    public static final String RK_SCHEDULER_JOB_PLACED = "scheduler.job.placed";
    public static final String RK_SCHEDULER_JOB_FINISHED = "scheduler.job.finished";
    public static final String RK_CONSOLE_DOCKER_FAILOVER = "console.docker.failover";
    public static final String RK_CONSOLE_ALERT_FIRING = "console.alert.firing";

    private MqTopologyStandard() {
    }
}
