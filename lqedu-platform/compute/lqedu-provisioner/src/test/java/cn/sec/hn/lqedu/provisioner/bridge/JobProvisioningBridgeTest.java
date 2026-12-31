package cn.sec.hn.lqedu.provisioner.bridge;

import cn.sec.hn.lqedu.provider.ComputeProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 计算面三服务串联（scheduler → provisioner → node-agent）与崩溃重启重放测试（ACR-27）。
 */
class JobProvisioningBridgeTest {

    private JobAttemptRepository repo;
    private List<String> schedulerReports;
    private List<UUID> launchedAttempts;
    private List<UUID> destroyedAttempts;
    private SchedulerBridgeClient.ClaimedJob nextClaim;
    private JobProvisioningBridge bridge;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:prov_bridge_" + UUID.randomUUID().toString().replace("-", "")
                        + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS provisioner");
        new ResourceDatabasePopulator(new ClassPathResource("db/provisioner/V2__job_provision_attempt.sql"))
                .execute(ds);
        repo = new JobAttemptRepository(jdbc);
        schedulerReports = new ArrayList<>();
        launchedAttempts = new ArrayList<>();
        destroyedAttempts = new ArrayList<>();

        SchedulerBridgeClient schedulerStub = new SchedulerBridgeClient() {
            @Override
            public Optional<ClaimedJob> claimNext(String workerId, int leaseSeconds) {
                ClaimedJob current = nextClaim;
                nextClaim = null;
                return Optional.ofNullable(current);
            }

            @Override
            public void reportRuntime(UUID jobId, String status, String instanceId,
                                      String workspaceUrl, String reason) {
                schedulerReports.add(jobId + ":" + status + ":" + instanceId + ":" + workspaceUrl);
            }
        };

        NodeAgentBridgeClient nodeAgentStub = new NodeAgentBridgeClient() {
            @Override
            public boolean isRemoteAgentEnabled() {
                return true;
            }

            @Override
            public AgentLaunchResult launch(UUID attemptId, UUID jobId, UUID userId, String labId,
                                            String imageId, int cpuCores, int memoryMb, String basePath) {
                launchedAttempts.add(attemptId);
                return new AgentLaunchResult(
                        attemptId,
                        "sim-" + attemptId.toString().substring(0, 8),
                        "127.0.0.1",
                        18888,
                        basePath + "/lab",
                        "RUNNING");
            }

            @Override
            public void destroy(UUID attemptId) {
                destroyedAttempts.add(attemptId);
            }

            @Override
            public List<String> logs(UUID attemptId, int tail) {
                return List.of("ready");
            }
        };

        bridge = new JobProvisioningBridge(
                schedulerStub, nodeAgentStub, mock(ComputeProvider.class), repo,
                false, "provisioner-test", 120);
    }

    @Test
    @DisplayName("领取 PLACED 作业 → 下发 node-agent → 回写 RUNNING 与 workspaceUrl")
    void pollsSchedulerDispatchesNodeAgentAndReportsRunning() {
        UUID jobId = UUID.randomUUID();
        nextClaim = new SchedulerBridgeClient.ClaimedJob(
                jobId, "PLACED", "LAB_WORKSPACE", UUID.randomUUID(), "lab-pytorch-linear",
                "jupyter/base-notebook:latest", 2, 2048, 1, "node-01", "pool-teaching");

        Optional<JobAttemptRepository.JobAttempt> result = bridge.pollAndProvisionOnce();
        assertThat(result).isPresent();
        JobAttemptRepository.JobAttempt attempt = result.get();
        assertThat(attempt.status()).isEqualTo("RUNNING");
        assertThat(attempt.instanceId()).startsWith("sim-");
        assertThat(attempt.workspaceUrl()).endsWith("/proxy/jupyter/lab");
        assertThat(launchedAttempts).containsExactly(attempt.attemptId());
        assertThat(schedulerReports).hasSize(2);
        assertThat(schedulerReports.get(0)).contains(":PROVISIONING:");
        assertThat(schedulerReports.get(1)).contains(":RUNNING:").contains("/proxy/jupyter/lab");

        bridge.destroyJob(jobId);
        assertThat(destroyedAttempts).containsExactly(attempt.attemptId());
        assertThat(repo.find(jobId).orElseThrow().status()).isEqualTo("STOPPED");
    }

    @Test
    @DisplayName("ACR-27：模拟 provisioner 崩溃重启后自动重放滞留 PROVISIONING 作业")
    void reconcilesPendingAttemptAfterCrashRestart() {
        UUID jobId = UUID.randomUUID();
        UUID attemptId = UUID.randomUUID();
        // 模拟崩溃前已落库 PROVISIONING 但尚未完成拉起和回写
        repo.upsertProvisioning(jobId, attemptId, 1, UUID.randomUUID(), "lab-llm-rag-demo",
                "jupyter/base-notebook:latest", 2, 4096, "node-02", "pool-research");

        List<JobAttemptRepository.JobAttempt> replayed = bridge.reconcilePendingAttempts();
        assertThat(replayed).hasSize(1);
        assertThat(replayed.get(0).attemptId()).isEqualTo(attemptId);
        assertThat(replayed.get(0).status()).isEqualTo("RUNNING");
        assertThat(launchedAttempts).containsExactly(attemptId);
        assertThat(schedulerReports).hasSize(1);
        assertThat(schedulerReports.get(0)).contains(jobId + ":RUNNING:");
    }
}
