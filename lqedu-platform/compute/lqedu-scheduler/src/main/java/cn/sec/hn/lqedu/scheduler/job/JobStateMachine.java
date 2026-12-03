package cn.sec.hn.lqedu.scheduler.job;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.http.HttpStatus;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 作业状态机 [TD-6.5]。
 *
 * <p>只允许图上的边；非法迁移统一 409，并携带 SYS-1009，便于控制台定位。
 */
public final class JobStateMachine {

    private static final Map<JobStatus, Set<JobStatus>> ALLOWED = buildAllowed();

    private JobStateMachine() {
    }

    public static boolean canTransition(JobStatus from, JobStatus to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    public static void requireTransition(JobStatus from, JobStatus to) {
        if (!canTransition(from, to)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "非法状态迁移：" + from + " → " + to + "（SYS-1009）");
        }
    }

    private static Map<JobStatus, Set<JobStatus>> buildAllowed() {
        Map<JobStatus, Set<JobStatus>> allowed = new EnumMap<>(JobStatus.class);
        allowed.put(JobStatus.SUBMITTED, EnumSet.of(JobStatus.QUEUED));
        allowed.put(JobStatus.QUEUED, EnumSet.of(JobStatus.PLACED, JobStatus.CANCELED));
        allowed.put(JobStatus.PLACED, EnumSet.of(JobStatus.PROVISIONING, JobStatus.PREEMPTED,
                JobStatus.CANCELED));
        allowed.put(JobStatus.PROVISIONING, EnumSet.of(JobStatus.RUNNING, JobStatus.FAILED));
        allowed.put(JobStatus.RUNNING, EnumSet.of(JobStatus.PAUSED, JobStatus.FINISHING,
                JobStatus.FAILED, JobStatus.PREEMPTED));
        allowed.put(JobStatus.PAUSED, EnumSet.of(JobStatus.RUNNING));
        allowed.put(JobStatus.FINISHING, EnumSet.of(JobStatus.SUCCEEDED));
        allowed.put(JobStatus.PREEMPTED, EnumSet.of(JobStatus.QUEUED));
        return allowed;
    }
}
