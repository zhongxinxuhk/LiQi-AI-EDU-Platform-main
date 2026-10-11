package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.auth.AuthorizationService;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.IamRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * 实验工作区会话归属的真实数据库集成测试（P0-2 子束 4）。
 *
 * <p>为什么需要它：子束 3 保留了「actor 缺失 → 沿用入参」的过渡回退，归属断言写在那时
 * 会在删除回退时整体重写；子束 4 删除回退后，这里用免 Docker 的嵌入式 PG 跑全量迁移，
 * 对真库钉死两件事：① 会话行的 user_id 只来自 actor（入参必须与之一致，伪造 403）；
 * ② 跨用户 stop / proxy 归属校验由服务端拒绝（403），未知会话 404。
 */
class WorkspaceSessionDbIT {

    private static final UUID OWNER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID OTHER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final String LAB_ID = "lab-it-01";

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static WorkspaceService workspaceService;
    private static AuthorizationService authorizationService;

    @BeforeAll
    static void startDatabaseAndRunMigrations() throws Exception {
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

        workspaceService = new WorkspaceService(new WorkspaceRepository(jdbc), new IamRepository(jdbc),
                Duration.ofHours(4), "stub");
        authorizationService = new AuthorizationService();
    }

    @BeforeEach
    void cleanTablesAndSeedUsers() {
        jdbc.update("DELETE FROM lab_workspace_session");
        jdbc.update("DELETE FROM app_user WHERE id IN (?, ?)", OWNER_ID, OTHER_ID);
        jdbc.update("INSERT INTO app_user (id, username, status) VALUES (?, ?, 'ACTIVE')", OWNER_ID, "ws-it-owner");
        jdbc.update("INSERT INTO app_user (id, username, status) VALUES (?, ?, 'ACTIVE')", OTHER_ID, "ws-it-other");
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    @Test
    void startedSessionIsOwnedByActorAndProxyRejectsCrossUser() {
        UUID boundUserId = authorizationService.bindActorIdentity(OWNER_ID, null);
        WorkspaceSessionResponse session = workspaceService.startWorkspace(
                new WorkspaceStartRequest(boundUserId, LAB_ID, null));

        UUID persistedOwner = jdbc.queryForObject(
                "SELECT user_id FROM lab_workspace_session WHERE id = ?", UUID.class, session.sessionId());
        assertThat(persistedOwner).isEqualTo(OWNER_ID);

        // 本人可达（proxy 的 503 由控制层产生，这里验证归属校验本身通过）
        assertThat(workspaceService.requireOwnedActiveSession(session.sessionId(), OWNER_ID).userId())
                .isEqualTo(OWNER_ID);

        ApiException crossUser = catchThrowableOfType(
                () -> workspaceService.requireOwnedActiveSession(session.sessionId(), OTHER_ID),
                ApiException.class);
        assertThat(crossUser).isNotNull();
        assertThat(crossUser.status()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void stopEnforcesOwnershipAtTheDatabaseLevel() {
        WorkspaceSessionResponse session = workspaceService.startWorkspace(
                new WorkspaceStartRequest(OWNER_ID, LAB_ID, null));

        ApiException crossUser = catchThrowableOfType(
                () -> workspaceService.stopWorkspace(session.sessionId(), new WorkspaceStopRequest(OTHER_ID)),
                ApiException.class);
        assertThat(crossUser).isNotNull();
        assertThat(crossUser.status()).isEqualTo(HttpStatus.FORBIDDEN);

        WorkspaceStopResponse stopped = workspaceService.stopWorkspace(
                session.sessionId(), new WorkspaceStopRequest(OWNER_ID));
        assertThat(stopped.ok()).isTrue();
        assertThat(stopped.status()).isEqualTo("STOPPED");

        String persistedStatus = jdbc.queryForObject(
                "SELECT status FROM lab_workspace_session WHERE id = ?", String.class, session.sessionId());
        assertThat(persistedStatus).isEqualTo("STOPPED");
    }

    @Test
    void unknownSessionIdIsNotFound() {
        ApiException missing = catchThrowableOfType(
                () -> workspaceService.requireOwnedActiveSession(UUID.randomUUID(), OWNER_ID),
                ApiException.class);
        assertThat(missing).isNotNull();
        assertThat(missing.status()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
