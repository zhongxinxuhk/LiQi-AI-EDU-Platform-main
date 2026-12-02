package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * IAM 登录/用户链路运行期数据源：默认库、切主、主宕切备与自检 [TD-7.4.2]。
 */
class IamUserDataSourceTest {

    @Test
    void usesDefaultUntilAssignmentThenFailsOverToStandby() throws Exception {
        DataSource defaultDb = database("default", 1);
        DataSource primary = database("primary", 2);
        DataSource standby = database("standby", 3);
        IamUserDataSource router = new IamUserDataSource(defaultDb);

        assertThat(count(router)).isEqualTo(1L);
        assertThat(router.status()).containsEntry("configured", false)
                .containsEntry("activeRole", "DEFAULT");

        router.install(primary, standby, target("primary"), target("standby"));
        assertThat(count(router)).isEqualTo(2L);
        assertThat(router.activeRole()).isEqualTo("PRIMARY");

        DataSource failedPrimary = mock(DataSource.class);
        when(failedPrimary.getConnection()).thenThrow(new SQLException("connection refused"));
        router.install(failedPrimary, standby, target("primary"), target("standby"));

        assertThat(count(router)).isEqualTo(3L);
        assertThat(router.activeRole()).isEqualTo("STANDBY");
        Map<String, Object> status = router.status();
        assertThat(status).containsEntry("switches", 1)
                .containsEntry("primaryAvailable", false)
                .containsEntry("standbyAvailable", true);
        assertThat(String.valueOf(status.get("lastError"))).contains("已切备");

        Map<String, Object> check = router.selfCheck();
        assertThat(check).containsEntry("ok", true)
                .containsEntry("activeRole", "STANDBY")
                .containsEntry("userCount", 3L);
    }

    private long count(IamUserDataSource router) {
        Long value = new JdbcTemplate(router).queryForObject("SELECT COUNT(*) FROM app_user", Long.class);
        return value == null ? 0 : value;
    }

    private DataSource database(String name, int users) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:iam-user-" + name + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
        dataSource.setDriverClassName("org.h2.Driver");
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE app_user (id UUID PRIMARY KEY)");
        for (int i = 0; i < users; i++) {
            jdbc.update("INSERT INTO app_user(id) VALUES (?)", java.util.UUID.randomUUID());
        }
        return dataSource;
    }

    private IamUserDataSource.Target target(String role) {
        return new IamUserDataSource.Target(role, role.toUpperCase(), "POSTGRESQL",
                "127.0.0.1", 5432, "iam", "root", "");
    }
}