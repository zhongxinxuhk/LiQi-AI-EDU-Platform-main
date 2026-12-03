package cn.sec.hn.lqedu.scheduler.job;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 作业状态机边界 [TD-6.5]。
 */
class JobStateMachineTest {

    @Test
    void followsOnlyDeclaredEdges() {
        assertThat(JobStateMachine.canTransition(JobStatus.SUBMITTED, JobStatus.QUEUED)).isTrue();
        assertThat(JobStateMachine.canTransition(JobStatus.QUEUED, JobStatus.PLACED)).isTrue();
        assertThat(JobStateMachine.canTransition(JobStatus.PLACED, JobStatus.PREEMPTED)).isTrue();
        assertThat(JobStateMachine.canTransition(JobStatus.PLACED, JobStatus.CANCELED)).isTrue();
        assertThat(JobStateMachine.canTransition(JobStatus.PREEMPTED, JobStatus.QUEUED)).isTrue();
        assertThat(JobStateMachine.canTransition(JobStatus.FINISHING, JobStatus.SUCCEEDED)).isTrue();

        assertThat(JobStateMachine.canTransition(JobStatus.QUEUED, JobStatus.RUNNING)).isFalse();
        assertThat(JobStateMachine.canTransition(JobStatus.SUCCEEDED, JobStatus.QUEUED)).isFalse();
        assertThat(JobStateMachine.canTransition(JobStatus.PAUSED, JobStatus.CANCELED)).isFalse();
        assertThat(JobStateMachine.canTransition(JobStatus.RUNNING, JobStatus.SUCCEEDED)).isFalse();
    }

    @Test
    void rejectsIllegalTransitionWithSys1009() {
        assertThatThrownBy(() ->
                JobStateMachine.requireTransition(JobStatus.QUEUED, JobStatus.RUNNING))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("SYS-1009")
                .hasMessageContaining("QUEUED")
                .hasMessageContaining("RUNNING");
    }
}
