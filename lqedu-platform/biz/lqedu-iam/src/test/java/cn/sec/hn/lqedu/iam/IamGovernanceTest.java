package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IamGovernanceTest {

    private JdbcTemplate jdbc;
    private IamService iamService;
    private IamGovernanceService governanceService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:iam_gov_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE app_user (
                    id UUID PRIMARY KEY,
                    username VARCHAR(120) NOT NULL UNIQUE,
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                )
                """);
        jdbc.execute("""
                CREATE TABLE app_user_role (
                    user_id UUID NOT NULL,
                    role VARCHAR(32) NOT NULL,
                    PRIMARY KEY (user_id, role)
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_security_policy (
                    id VARCHAR(32) PRIMARY KEY,
                    max_login_attempts INTEGER NOT NULL DEFAULT 5,
                    lockout_minutes INTEGER NOT NULL DEFAULT 15,
                    min_password_length INTEGER NOT NULL DEFAULT 8,
                    require_strong_password BOOLEAN NOT NULL DEFAULT FALSE,
                    session_timeout_minutes INTEGER NOT NULL DEFAULT 120,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_login_lockout (
                    username VARCHAR(120) PRIMARY KEY,
                    failed_attempts INTEGER NOT NULL DEFAULT 0,
                    locked_until TIMESTAMP WITH TIME ZONE,
                    last_failed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);

        UUID adminId = UUID.randomUUID();
        UUID teacherId = UUID.randomUUID();
        UUID stu1 = UUID.randomUUID();
        UUID stu2 = UUID.randomUUID();
        jdbc.update("INSERT INTO app_user (id, username, status) VALUES (?, 'admin', 'ACTIVE')", adminId);
        jdbc.update("INSERT INTO app_user (id, username, status) VALUES (?, 't1', 'ACTIVE')", teacherId);
        jdbc.update("INSERT INTO app_user (id, username, status) VALUES (?, 's1', 'ACTIVE')", stu1);
        jdbc.update("INSERT INTO app_user (id, username, status) VALUES (?, 's2', 'FROZEN')", stu2);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, 'admin')", adminId);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, 'teacher')", teacherId);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, 'student')", stu1);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, 'student')", stu2);

        iamService = mock(IamService.class);
        IamGovernanceRepository repo = new IamGovernanceRepository(jdbc, jdbc);
        governanceService = new IamGovernanceService(repo, iamService);
        mockMvc = MockMvcBuilders.standaloneSetup(new IamGovernanceController(governanceService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("角色目录：返回真实在库活跃与冻结用户数")
    void listRolesReturnsRealCounts() throws Exception {
        mockMvc.perform(get("/api/admin/iam/roles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("admin"))
                .andExpect(jsonPath("$[0].totalUsers").value(1))
                .andExpect(jsonPath("$[2].role").value("student"))
                .andExpect(jsonPath("$[2].totalUsers").value(2))
                .andExpect(jsonPath("$[2].activeUsers").value(1))
                .andExpect(jsonPath("$[2].frozenUsers").value(1));
    }

    @Test
    @DisplayName("批量导入用户：区分新建、跳过重复与校验失败")
    void batchImportClassifiesOutcomes() throws Exception {
        UUID newId = UUID.randomUUID();
        when(iamService.createUser(any())).thenAnswer(invocation -> {
            AdminCreateUserRequest req = invocation.getArgument(0);
            if ("dup_stu".equals(req.username())) {
                throw new ApiException(HttpStatus.CONFLICT, "账号已存在。");
            }
            return new IdentityResponse(newId, req.username(), List.of(AuthRole.student), List.of(), null, "ACTIVE", false, true);
        });

        mockMvc.perform(post("/api/admin/iam/users/batch-import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "skipExisting": true,
                                  "users": [
                                    {"username": "new_stu", "password": "Password123", "roles": ["student"]},
                                    {"username": "dup_stu", "password": "Password123", "roles": ["student"]},
                                    {"username": "", "password": "Password123", "roles": ["student"]}
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.skipped").value(1))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.results[0].outcome").value("CREATED"))
                .andExpect(jsonPath("$.results[1].outcome").value("SKIPPED"))
                .andExpect(jsonPath("$.results[2].outcome").value("FAILED"));
    }

    @Test
    @DisplayName("安全策略与登录防爆破锁定及管理员解锁")
    void securityPolicyAndBruteForceLockout() throws Exception {
        mockMvc.perform(put("/api/admin/iam/security-policy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "maxLoginAttempts": 3,
                                  "lockoutMinutes": 10,
                                  "minPasswordLength": 8,
                                  "requireStrongPassword": true,
                                  "sessionTimeoutMinutes": 60
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxLoginAttempts").value(3))
                .andExpect(jsonPath("$.requireStrongPassword").value(true));

        governanceService.onPasswordLoginFailed("alice");
        governanceService.onPasswordLoginFailed("alice");
        governanceService.assertNotLocked("alice");
        governanceService.onPasswordLoginFailed("alice");

        ApiException lockedEx = assertThrows(ApiException.class, () -> governanceService.assertNotLocked("alice"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, lockedEx.status());

        mockMvc.perform(get("/api/admin/iam/lockouts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").value("alice"))
                .andExpect(jsonPath("$[0].currentlyLocked").value(true));

        mockMvc.perform(post("/api/admin/iam/lockouts/alice/unlock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unlocked").value(true));

        governanceService.assertNotLocked("alice");
    }
}
