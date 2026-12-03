package cn.sec.hn.lqedu.scheduler.job;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.http.HttpStatus;

import java.util.Locale;

/**
 * 调度作业状态 [TD-6.5]。
 */
public enum JobStatus {
    SUBMITTED,
    QUEUED,
    PLACED,
    PROVISIONING,
    RUNNING,
    PAUSED,
    FINISHING,
    SUCCEEDED,
    FAILED,
    CANCELED,
    PREEMPTED;

    public boolean terminal() {
        return this == SUCCEEDED || this == FAILED || this == CANCELED;
    }

    public static JobStatus parse(String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "目标状态不能为空。");
        }
        try {
            return JobStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "未知作业状态：" + value);
        }
    }
}
