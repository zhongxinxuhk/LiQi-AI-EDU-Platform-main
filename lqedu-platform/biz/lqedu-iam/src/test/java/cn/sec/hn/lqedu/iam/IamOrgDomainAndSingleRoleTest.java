package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IamOrgDomainAndSingleRoleTest {

    private static final Pattern ORG_ID_PATTERN = Pattern.compile("\"organizationId\":\"([0-9a-f\\-]+)\"");
    private static final Pattern ID_PATTERN = Pattern.compile("\"id\":\"([0-9a-f\\-]+)\"");
    private static final Pattern CODE_PATTERN = Pattern.compile("\"inviteCode\":\"([A-Z0-9\\-]+)\"");

    private JdbcTemplate jdbc;
    private MockMvc mockMvc;
    private UUID founderId;
    private UUID teacherCandidateId;
    private UUID studentCandidateId;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:iam_org_domain_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE app_user (
                    id UUID PRIMARY KEY,
                    username VARCHAR(120) NOT NULL UNIQUE,
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
                    is_platform_admin BOOLEAN NOT NULL DEFAULT FALSE,
                    token_version INTEGER NOT NULL DEFAULT 1,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbc.execute("""
                CREATE TABLE app_user_role (
                    user_id UUID NOT NULL,
                    role VARCHAR(32) NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (user_id, role)
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_organization (
                    id UUID PRIMARY KEY,
                    channel_id VARCHAR(160),
                    code VARCHAR(80) NOT NULL UNIQUE,
                    name VARCHAR(200) NOT NULL,
                    short_name VARCHAR(120),
                    unified_social_credit_code VARCHAR(64) UNIQUE,
                    owner_user_id UUID,
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_organization_domain (
                    id UUID PRIMARY KEY,
                    organization_id UUID NOT NULL,
                    domain VARCHAR(255) NOT NULL UNIQUE,
                    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_org_member (
                    id UUID PRIMARY KEY,
                    organization_id UUID NOT NULL,
                    user_id UUID NOT NULL,
                    role VARCHAR(32) NOT NULL,
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
                    member_no VARCHAR(120),
                    department_name VARCHAR(160),
                    joined_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    ended_at TIMESTAMP WITH TIME ZONE,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_role_transition_request (
                    id UUID PRIMARY KEY,
                    organization_id UUID NOT NULL,
                    user_id UUID NOT NULL,
                    from_role VARCHAR(32) NOT NULL,
                    to_role VARCHAR(32) NOT NULL,
                    reason TEXT,
                    evidence_url TEXT,
                    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
                    reviewer_id UUID,
                    review_comment TEXT,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    reviewed_at TIMESTAMP WITH TIME ZONE
                )
                """);
        jdbc.execute("""
                CREATE TABLE iam_org_invitation (
                    id UUID PRIMARY KEY,
                    organization_id UUID NOT NULL,
                    invite_type VARCHAR(32) NOT NULL,
                    target_class_id UUID,
                    invite_code VARCHAR(80) NOT NULL UNIQUE,
                    target_email_or_mobile VARCHAR(180),
                    created_by UUID,
                    max_uses INTEGER NOT NULL DEFAULT 1,
                    used_count INTEGER NOT NULL DEFAULT 0,
                    expires_at TIMESTAMP WITH TIME ZONE,
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);

        founderId = UUID.randomUUID();
        teacherCandidateId = UUID.randomUUID();
        studentCandidateId = UUID.randomUUID();
        jdbc.update("INSERT INTO app_user (id, username) VALUES (?, 'founder')", founderId);
        jdbc.update("INSERT INTO app_user (id, username) VALUES (?, 't_wang')", teacherCandidateId);
        jdbc.update("INSERT INTO app_user (id, username) VALUES (?, 's_li')", studentCandidateId);

        IamOrgDomainRepository repo = new IamOrgDomainRepository(jdbc);
        IamOrgDomainService service = new IamOrgDomainService(repo);
        mockMvc = MockMvcBuilders.standaloneSetup(new IamOrgDomainController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("完整机构域生命周期：建域成域主 -> 教师提权 -> 域主转让 -> 学生严格互斥拦截")
    void fullOrgDomainAndStrictSingleRoleFlow() throws Exception {
        // 1. 注册用户自建机构域，自动成为 ORG_OWNER 且 token_version 递增至 2
        MvcResult orgRes = mockMvc.perform(post("/api/iam/organizations/create")
                        .header("X-LQEDU-Actor-User-Id", founderId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "HNSEC-EDU",
                                  "name": "湖南网络安全学院",
                                  "shortName": "湖网安",
                                  "unifiedSocialCreditCode": "12430000444888001X",
                                  "primaryDomain": "hnsec.edu.cn",
                                  "memberNo": "T0001"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ORG_OWNER"))
                .andExpect(jsonPath("$.orgCode").value("HNSEC-EDU"))
                .andExpect(jsonPath("$.tokenVersion").value(2))
                .andReturn();
        String orgId = extract(ORG_ID_PATTERN, orgRes.getResponse().getContentAsString());

        // 2. 域主发出 TEACHER 邀请码，新用户接受后定型为唯一 TEACHER
        MvcResult invRes = mockMvc.perform(post("/api/iam/organizations/{orgId}/invitations", orgId)
                        .header("X-LQEDU-Actor-User-Id", founderId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inviteType\":\"TEACHER\",\"maxUses\":2}"))
                .andExpect(status().isOk())
                .andReturn();
        String teacherInviteCode = extract(CODE_PATTERN, invRes.getResponse().getContentAsString());

        mockMvc.perform(post("/api/iam/invitations/{code}/accept", teacherInviteCode)
                        .header("X-LQEDU-Actor-User-Id", teacherCandidateId.toString())
                        .param("memberNo", "T0002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("TEACHER"))
                .andExpect(jsonPath("$.tokenVersion").value(2));

        // 3. 教师申请提权为 ORG_ADMIN -> 域主审批通过 -> 原子切换为 ORG_ADMIN 且 token_version 递增至 3
        MvcResult transRes = mockMvc.perform(post("/api/iam/role-transitions")
                        .header("X-LQEDU-Actor-User-Id", teacherCandidateId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "organizationId": "%s",
                                  "toRole": "ORG_ADMIN",
                                  "reason": "担任学院实训平台负责人"
                                }
                                """.formatted(orgId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        String transitionId = extract(ID_PATTERN, transRes.getResponse().getContentAsString());

        mockMvc.perform(post("/api/iam/role-transitions/{id}/approve", transitionId)
                        .header("X-LQEDU-Actor-User-Id", founderId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"同意任命\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ORG_ADMIN"))
                .andExpect(jsonPath("$.tokenVersion").value(3));

        // 4. 域主转让给 ORG_ADMIN -> 双方原子互换且 token_version 均递增
        mockMvc.perform(post("/api/iam/organizations/{orgId}/transfer-owner", orgId)
                        .header("X-LQEDU-Actor-User-Id", founderId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUserId\":\"" + teacherCandidateId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ORG_OWNER"))
                .andExpect(jsonPath("$.tokenVersion").value(4));

        mockMvc.perform(get("/internal/iam/users/{userId}/token-version", founderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ORG_ADMIN"))
                .andExpect(jsonPath("$.tokenVersion").value(3));

        // 5. 未入域学生通过教务内部接口绑定为唯一 STUDENT，并验证严格单角色互斥
        mockMvc.perform(post("/internal/iam/members/bind-student-if-unassigned")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "organizationId": "%s",
                                  "userId": "%s",
                                  "memberNo": "20260101"
                                }
                                """.formatted(orgId, studentCandidateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.tokenVersion").value(2));

        // 6. 铁律验证：学生禁止转为教师（即使通过角色变更审批或接受教师邀请码，均返回 409 Conflict）
        mockMvc.perform(post("/api/iam/role-transitions")
                        .header("X-LQEDU-Actor-User-Id", studentCandidateId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "organizationId": "%s",
                                  "toRole": "TEACHER",
                                  "reason": "毕业返聘"
                                }
                                """.formatted(orgId)))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/iam/invitations/{code}/accept", teacherInviteCode)
                        .header("X-LQEDU-Actor-User-Id", studentCandidateId.toString()))
                .andExpect(status().isConflict());

        // 7. 铁律验证：教务批量核验入班资格时，拦截管理员/域主，放行在读学生
        mockMvc.perform(post("/internal/iam/members/verify-student-eligibility")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "organizationId": "%s",
                                  "userIds": ["%s", "%s"]
                                }
                                """.formatted(orgId, founderId, studentCandidateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eligible").value(false))
                .andExpect(jsonPath("$[0].currentRole").value("ORG_ADMIN"))
                .andExpect(jsonPath("$[1].eligible").value(true))
                .andExpect(jsonPath("$[1].currentRole").value("STUDENT"));
    }

    private String extract(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        if (!m.find()) {
            throw new IllegalStateException("Pattern " + pattern + " not found in: " + text);
        }
        return m.group(1);
    }
}
