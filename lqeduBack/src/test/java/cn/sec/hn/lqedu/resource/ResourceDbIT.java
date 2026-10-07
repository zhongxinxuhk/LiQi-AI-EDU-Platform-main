package cn.sec.hn.lqedu.resource;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 算力 / 存储模块的真实数据库集成测试（第 7 期子束 1）。
 *
 * <p>为什么需要它：K8s / MinIO 缓存表是手写 SQL 的读取端 —— mock 掉 Repository 就
 * 验证不到排序、字段映射、汇总推导与 CHECK / 唯一约束。这里用免 Docker 的嵌入式
 * PG 16.9 真实跑 {@code V1..V23} 迁移断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由用例在测试期写入，不进迁移脚本，
 * 也不写入任何被应用使用的库。汇总类用例先清表再插夹具，与用例执行顺序无关。
 */
class ResourceDbIT {

    private static final long GIB = 1024L * 1024 * 1024;

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static ComputeService computeService;
    private static StorageService storageService;

    private record SeedSnapshot(int computeNodes, int quotas, int storageBuckets) {
    }

    /** 迁移刚跑完、本类尚未写入任何夹具时的行数快照。 */
    private static SeedSnapshot seedAtMigration;

    @BeforeAll
    static void startDatabaseAndRunMigrations() throws Exception {
        // locale 钉成 C：与容器生产一致，避免中文 ORDER BY 随宿主机排序规则漂移。
        postgres = EmbeddedPostgres.builder()
                .setPort(0)
                .setLocaleConfig("locale", "C")
                .start();

        DataSource dataSource = postgres.getPostgresDatabase();
        jdbc = new JdbcTemplate(dataSource);

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        // 必须在写入任何夹具之前采样：迁移不得自带本域的种子数据
        seedAtMigration = new SeedSnapshot(
                count("sys_compute_node"),
                count("sys_quota"),
                count("sys_storage_bucket"));

        computeService = new ComputeService(new ComputeRepository(jdbc));
        storageService = new StorageService(new StorageRepository(jdbc));
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    /* ══════════════════════════════════════════════════════════════════
       一、迁移与种子口径
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void migrationsCarryNoResourceData() {
        assertThat(seedAtMigration.computeNodes()).isZero();
        assertThat(seedAtMigration.quotas()).isZero();
        assertThat(seedAtMigration.storageBuckets()).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、算力：节点名定序、字段映射与汇总推导
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void compute_listsNodesOrderedAndSummarizesFromRealRows() {
        resetComputeNodes();
        newComputeNode("it-gpu-c", "映射·离线节点", "OFFLINE", 4, null, null, 0);
        newComputeNode("it-gpu-a", "映射·A100", "ONLINE", 4, 85, 72, 12);
        newComputeNode("it-gpu-b", "映射·V100", "ONLINE", 2, 62, 58, 8);

        ComputeOverviewResponse response = computeService.overview();

        assertThat(response.nodes()).extracting(ComputeNodeResponse::nodeName)
                .containsExactly("it-gpu-a", "it-gpu-b", "it-gpu-c");
        ComputeNodeResponse first = response.nodes().get(0);
        assertThat(first.displayName()).isEqualTo("映射·A100");
        assertThat(first.status()).isEqualTo("ONLINE");
        assertThat(first.gpuCount()).isEqualTo(4);
        assertThat(first.gpuUsagePercent()).isEqualTo(85);
        assertThat(first.memUsagePercent()).isEqualTo(72);
        assertThat(first.runningTasks()).isEqualTo(12);
        assertThat(first.updatedAt()).isNotNull();
        assertThat(response.nodes().get(2).gpuUsagePercent()).isNull();

        ComputeSummaryResponse summary = response.summary();
        assertThat(summary.totalNodes()).isEqualTo(3);
        assertThat(summary.onlineNodes()).isEqualTo(2);
        assertThat(summary.totalGpus()).isEqualTo(10);
        assertThat(summary.runningTasks()).isEqualTo(20);
        // (85 + 62) / 2 = 73.5 → 74；无用量样本的节点不参与平均
        assertThat(summary.avgGpuUsagePercent()).isEqualTo(74L);

        assertThat(response.notIntegrated()).isNotEmpty();
        assertThat(response.notIntegrated()).allSatisfy(item -> assertThat(item).contains("未接入"));
    }

    /* ══════════════════════════════════════════════════════════════════
       三、算力：CHECK 与唯一约束
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void compute_constraintsRejectInvalidRowsAndDuplicates() {
        resetComputeNodes();
        newComputeNode("it-gpu-constraint", "约束节点", "ONLINE", 1, 10, 10, 0);

        // 状态枚举
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_compute_node (id, node_name, status)
                VALUES (?, 'it-gpu-bad', 'BROKEN')
                """, UUID.randomUUID()))
                .isInstanceOf(DataAccessException.class);

        // 利用率区间
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_compute_node (id, node_name, gpu_usage_percent)
                VALUES (?, 'it-gpu-bad-usage', 101)
                """, UUID.randomUUID()))
                .isInstanceOf(DataAccessException.class);

        // 卡数非负
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_compute_node (id, node_name, gpu_count)
                VALUES (?, 'it-gpu-bad-count', -1)
                """, UUID.randomUUID()))
                .isInstanceOf(DataAccessException.class);

        // 节点名唯一
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_compute_node (id, node_name)
                VALUES (?, 'it-gpu-constraint')
                """, UUID.randomUUID()))
                .isInstanceOf(DataAccessException.class);
    }

    /* ══════════════════════════════════════════════════════════════════
       四、配额（预留）：每用户每类型唯一、随用户级联清理
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void quota_enforcesPerUserTypeUniquenessAndCascades() {
        resetQuotas();
        UUID user = newUser("it-quota-user");

        jdbc.update("""
                INSERT INTO sys_quota (id, user_id, quota_type, limit_amount, used_amount, unit)
                VALUES (?, ?, 'COMPUTE', 100.0000, 25.0000, 'GPU·小时')
                """, UUID.randomUUID(), user);

        // 同用户同类型重复 → 拒绝
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_quota (id, user_id, quota_type, limit_amount, unit)
                VALUES (?, ?, 'COMPUTE', 50.0000, 'GPU·小时')
                """, UUID.randomUUID(), user))
                .isInstanceOf(DataAccessException.class);

        // 同用户不同类型 → 允许
        jdbc.update("""
                INSERT INTO sys_quota (id, user_id, quota_type, limit_amount, unit)
                VALUES (?, ?, 'STORAGE', 10.0000, 'GB')
                """, UUID.randomUUID(), user);

        // 非法类型 → 拒绝
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_quota (id, user_id, quota_type, limit_amount, unit)
                VALUES (?, ?, 'NETWORK', 1.0000, 'Mbps')
                """, UUID.randomUUID(), user))
                .isInstanceOf(DataAccessException.class);

        // 删除用户 → 配额级联清理
        jdbc.update("DELETE FROM app_user WHERE id = ?", user);
        assertThat(count("sys_quota")).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       五、存储：桶名定序、字段映射与汇总推导
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void storage_listsBucketsOrderedAndSummarizesFromRealRows() {
        resetStorageBuckets();
        newStorageBucket("it-bucket-b", "映射·数据集", GIB / 1024, GIB / 2048, 3L);
        newStorageBucket("it-bucket-a", "映射·模型", 5 * GIB, 3 * GIB, 12000L);

        StorageOverviewResponse response = storageService.overview();

        assertThat(response.buckets()).extracting(StorageBucketResponse::bucketName)
                .containsExactly("it-bucket-a", "it-bucket-b");
        StorageBucketResponse first = response.buckets().get(0);
        assertThat(first.displayName()).isEqualTo("映射·模型");
        assertThat(first.totalBytes()).isEqualTo(5 * GIB);
        assertThat(first.usedBytes()).isEqualTo(3 * GIB);
        assertThat(first.objectCount()).isEqualTo(12000L);
        assertThat(first.updatedAt()).isNotNull();

        StorageSummaryResponse summary = response.summary();
        assertThat(summary.totalBytes()).isEqualTo(5 * GIB + GIB / 1024);
        assertThat(summary.usedBytes()).isEqualTo(3 * GIB + GIB / 2048);
        assertThat(summary.availableBytes()).isEqualTo(summary.totalBytes() - summary.usedBytes());
        assertThat(summary.usagePercent()).isEqualTo(60L);

        assertThat(response.notIntegrated()).isNotEmpty();
        assertThat(response.notIntegrated()).allSatisfy(item -> assertThat(item).contains("未接入"));
    }

    @Test
    void storage_unknownBytesAreIgnoredAndUsageUndefinedWhenTotalZero() {
        resetStorageBuckets();
        newStorageBucket("it-bucket-unknown", "未知容量桶", null, null, null);
        newStorageBucket("it-bucket-zero", "零容量桶", 0L, 0L, 0L);

        StorageOverviewResponse response = storageService.overview();

        assertThat(response.buckets().get(0).totalBytes()).isNull();
        StorageSummaryResponse summary = response.summary();
        assertThat(summary.totalBytes()).isZero();
        assertThat(summary.usedBytes()).isZero();
        assertThat(summary.usagePercent()).isNull();
    }

    /* ══════════════════════════════════════════════════════════════════
       六、存储：CHECK 约束
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void storage_constraintsRejectInvalidRows() {
        resetStorageBuckets();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_storage_bucket (id, bucket_name, total_bytes)
                VALUES (?, 'it-bucket-bad-total', -1)
                """, UUID.randomUUID()))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_storage_bucket (id, bucket_name, object_count)
                VALUES (?, 'it-bucket-bad-objects', -5)
                """, UUID.randomUUID()))
                .isInstanceOf(DataAccessException.class);
    }

    /* ══════════════════════════════════════════════════════════════════
       夹具
       ══════════════════════════════════════════════════════════════════ */

    private static int count(String table) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return value == null ? 0 : value;
    }

    private static void resetComputeNodes() {
        jdbc.update("DELETE FROM sys_compute_node");
    }

    private static void resetStorageBuckets() {
        jdbc.update("DELETE FROM sys_storage_bucket");
    }

    private static void resetQuotas() {
        jdbc.update("DELETE FROM sys_quota");
    }

    private static UUID newUser(String username) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app_user (id, username, display_name_zh, status)
                VALUES (?, ?, '集成测试用户', 'ACTIVE')
                """, id, username);
        return id;
    }

    private static void newComputeNode(String nodeName, String displayName, String status,
                                       int gpuCount, Integer gpuUsage, Integer memUsage, int tasks) {
        jdbc.update("""
                INSERT INTO sys_compute_node
                    (id, node_name, display_name, status, gpu_count, gpu_usage_percent, mem_usage_percent, running_tasks)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), nodeName, displayName, status, gpuCount, gpuUsage, memUsage, tasks);
    }

    private static void newStorageBucket(String bucketName, String displayName,
                                         Long totalBytes, Long usedBytes, Long objectCount) {
        jdbc.update("""
                INSERT INTO sys_storage_bucket
                    (id, bucket_name, display_name, total_bytes, used_bytes, object_count)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), bucketName, displayName, totalBytes, usedBytes, objectCount);
    }
}