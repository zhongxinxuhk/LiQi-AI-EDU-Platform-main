package cn.sec.hn.lqedu.console.iam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 组织、域名、身份源的控制面契约测试 [TD-7.4 / ACR-35]。
 *
 * <p>使用独立临时 SQLite 库跑完整 Liquibase 变更；MockMvc 关闭过滤器，
 * 认证过滤器由 AuthFilter 自己的契约测试覆盖。</p>
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin"
})
@AutoConfigureMockMvc(addFilters = false)
class OrganizationControllerTest {

    private static Path database;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) throws Exception {
        database = Files.createTempFile("lqedu-org-idp-", ".db");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
    }

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void organizationDomainAndIdpLifecycle() throws Exception {
        mockMvc.perform(get("/api/v1/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schema").value("16"));

        MvcResult created = mockMvc.perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"HNU","name":"湖南大学","shortName":"湖大",
                                 "unifiedSocialCreditCode":"12345678901234567X"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("hnu"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        String orgId = body(created).get("id").asText();

        JsonNode organizations = body(mockMvc.perform(get("/api/v1/organizations"))
                .andExpect(status().isOk())
                .andReturn());
        JsonNode hnu = null;
        for (JsonNode organization : organizations) {
            if ("hnu".equals(organization.get("code").asText())) {
                hnu = organization;
            }
        }
        assertThat(hnu).isNotNull();
        assertThat(hnu.get("domain_count").asInt()).isZero();

        mockMvc.perform(put("/api/v1/organizations/{id}", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"湖南大学（更新）\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("hnu"))
                .andExpect(jsonPath("$.name").value("湖南大学（更新）"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"hnu\",\"name\":\"重复组织\"}"))
                .andExpect(status().isConflict());

        MvcResult primaryDomain = mockMvc.perform(post("/api/v1/organizations/{id}/domains", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"domain\":\"HNU.EDU.CN\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.domain").value("hnu.edu.cn"))
                .andExpect(jsonPath("$.is_primary").value(1))
                .andReturn();
        String primaryDomainId = body(primaryDomain).get("id").asText();

        mockMvc.perform(post("/api/v1/organizations/{id}/domains", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"domain\":\"hnu.edu.cn\"}"))
                .andExpect(status().isConflict());

        MvcResult secondaryDomain = mockMvc.perform(post("/api/v1/organizations/{id}/domains", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"domain\":\"cs.hnu.edu.cn\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.is_primary").value(0))
                .andReturn();
        String secondaryDomainId = body(secondaryDomain).get("id").asText();

        mockMvc.perform(put("/api/v1/organizations/{id}/domains/{domainId}", orgId, secondaryDomainId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"primary\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.is_primary").value(1));

        mockMvc.perform(get("/api/v1/organizations/{id}/domains", orgId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].domain").value("cs.hnu.edu.cn"))
                .andExpect(jsonPath("$[1].domain").value("hnu.edu.cn"));

        mockMvc.perform(post("/api/v1/organizations/{id}/idps", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"飞书主应用","type":"FEISHU","clientId":"cli_hnu",
                                 "secret":"app-secret","config":{"tenantKey":"tenant-hnu"},
                                 "priority":10}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("FEISHU"))
                .andExpect(jsonPath("$.is_default").value(1))
                .andExpect(jsonPath("$.has_secret").value(true))
                .andExpect(jsonPath("$.secret_cipher").doesNotExist())
                .andExpect(jsonPath("$.config.tenantKey").value("tenant-hnu"));

        MvcResult oidc = mockMvc.perform(post("/api/v1/organizations/{id}/idps", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"OIDC 备用","type":"OIDC","endpoint":"https://id.example/authorize",
                                 "clientId":"oidc-client","priority":20}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.is_default").value(0))
                .andReturn();
        String oidcId = body(oidc).get("id").asText();
        mockMvc.perform(put("/api/v1/organizations/{id}/idps/{idpId}", orgId, oidcId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"priority\":5,\"config\":{\"issuer\":\"https://id.example\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value(5))
                .andExpect(jsonPath("$.config.issuer").value("https://id.example"));

        String feishuId = body(mockMvc.perform(get("/api/v1/organizations/{id}/idps", orgId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn()).get(0).get("id").asText();

        mockMvc.perform(put("/api/v1/organizations/{id}/idps/{idpId}", orgId, feishuId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isConflict());

        mockMvc.perform(delete("/api/v1/organizations/{id}/idps/{idpId}", orgId, feishuId))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/organizations/{id}/idps/{idpId}/default", orgId, oidcId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.is_default").value(1));

        mockMvc.perform(delete("/api/v1/organizations/{id}/idps/{idpId}", orgId, feishuId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/organizations/{id}/idps", orgId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(oidcId))
                .andExpect(jsonPath("$[0].is_default").value(1))
                .andExpect(jsonPath("$[1].enabled").value(0));

        mockMvc.perform(delete("/api/v1/organizations/{id}/domains/{domainId}", orgId, primaryDomainId))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/organizations/{id}/domains", orgId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].domain").value("cs.hnu.edu.cn"))
                .andExpect(jsonPath("$[0].is_primary").value(1));

        mockMvc.perform(delete("/api/v1/organizations/{id}", orgId))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/organizations/{id}", orgId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));
    }

    @Test
    void rejectsInvalidOrganizationAndIdpInput() throws Exception {
        mockMvc.perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"中文 code\",\"name\":\"无效\"}"))
                .andExpect(status().isBadRequest());

        MvcResult org = mockMvc.perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"test-org\",\"name\":\"测试组织\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String orgId = body(org).get("id").asText();

        mockMvc.perform(post("/api/v1/organizations/{id}/domains", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"domain\":\"not a domain\"}"))
                .andExpect(status().isBadRequest());

        MvcResult ldap = mockMvc.perform(post("/api/v1/organizations/{id}/idps", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"LDAP\",\"type\":\"LDAP\",\"endpoint\":\"ldap://127.0.0.1:389\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mode").value("FORM"))
                .andReturn();
        String ldapId = body(ldap).get("id").asText();

        mockMvc.perform(put("/api/v1/organizations/{id}/idps/{idpId}", orgId, ldapId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isDefault\":false}"))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/v1/organizations/{id}/idps/{idpId}", orgId, ldapId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"OIDC\",\"endpoint\":\"https://id.example\","
                                + "\"clientId\":\"x\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("OIDC"))
                .andExpect(jsonPath("$.mode").value("REDIRECT"));

        mockMvc.perform(post("/api/v1/organizations/{id}/idps", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"非法默认\",\"type\":\"OIDC\",\"endpoint\":\"https://id.example\","
                                + "\"clientId\":\"x\",\"enabled\":false,\"isDefault\":true}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/organizations/{id}/idps", orgId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"配置含密钥\",\"type\":\"OIDC\",\"endpoint\":\"https://id.example\","
                                + "\"clientId\":\"x\",\"config\":{\"clientSecret\":\"oops\"}}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void oauth2ProviderCanBeConfigured() throws Exception {
        MvcResult organization = mockMvc.perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"oauth2-org\",\"name\":\"OAuth2 测试组织\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String organizationId = body(organization).get("id").asText();

        mockMvc.perform(post("/api/v1/organizations/{id}/idps", organizationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"通用 OAuth2","type":"OAUTH2",
                                 "endpoint":"https://idp.example.com/oauth2",
                                 "clientId":"oauth2-client","secret":"oauth2-credential",
                                 "config":{"scopes":"openid profile email","roleClaim":"roles"},
                                 "priority":30}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("OAUTH2"))
                .andExpect(jsonPath("$.has_secret").value(true))
                .andExpect(jsonPath("$.config.scopes").value("openid profile email"));

        mockMvc.perform(post("/api/v1/organizations/{id}/idps", organizationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"缺少 Client ID","type":"OAUTH2",
                                 "endpoint":"https://idp.example.com/oauth2"}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginChannelCatalogContainsBuiltinsAndNoCredentials() throws Exception {
        mockMvc.perform(get("/api/v1/iam/login-channels"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[0].code").value("FEISHU"))
                .andExpect(jsonPath("$[0].builtin").value(1))
                .andExpect(jsonPath("$[0].authorization_url")
                        .value("https://accounts.feishu.cn/open-apis/authen/v1/authorize"))
                .andExpect(jsonPath("$[0].client_id").doesNotExist())
                .andExpect(jsonPath("$[1].code").value("CHAOXING"))
                .andExpect(jsonPath("$[1].name").value("学习通"))
                .andExpect(jsonPath("$[1].builtin").value(1))
                .andExpect(jsonPath("$[1].authorization_url")
                        .value("https://auth.chaoxing.com/connect/oauth2/authorize"))
                .andExpect(jsonPath("$[1].token_url")
                        .value("https://auth.chaoxing.com/sns/oauth2/access_token/v1.0"))
                .andExpect(jsonPath("$[1].userinfo_url")
                        .value("https://v1.chaoxing.com/backSchool/user/getUserByTokenNew"))
                .andExpect(jsonPath("$[1].client_id").doesNotExist())
                .andExpect(jsonPath("$[2].code").value("GITHUB"))
                .andExpect(jsonPath("$[2].authorization_url")
                        .value("https://github.com/login/oauth/authorize"))
                .andExpect(jsonPath("$[6].code").value("MODELSCOPE"));

        MvcResult created = mockMvc.perform(post("/api/v1/iam/login-channels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"CUSTOM_SSO","name":"单位统一登录","protocol":"OIDC",
                                 "authorizationUrl":"https://sso.example.edu/authorize",
                                 "tokenUrl":"https://sso.example.edu/token",
                                 "userinfoUrl":"https://sso.example.edu/userinfo",
                                 "qrLoginUrl":"https://sso.example.edu/qr",
                                 "scopes":"openid profile","sortOrder":70}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("CUSTOM_SSO"))
                .andExpect(jsonPath("$.builtin").value(0))
                .andReturn();
        String id = body(created).get("id").asText();

        mockMvc.perform(put("/api/v1/iam/login-channels/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"单位统一登录（新）","protocol":"OIDC",
                                 "authorizationUrl":"https://sso.example.edu/oauth2/authorize",
                                 "enabled":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("单位统一登录（新）"))
                .andExpect(jsonPath("$.enabled").value(0))
                .andExpect(jsonPath("$.token_url").value("https://sso.example.edu/token"));

        mockMvc.perform(delete("/api/v1/iam/login-channels/{id}", "builtin-feishu"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/v1/iam/login-channels/{id}", id))
                .andExpect(status().isNoContent());

        // 验证 LDAP（支持 ldaps://）、CAS、SAML 渠道可正常添加、更新与删除，且非 LDAP 拒绝 ldap://
        MvcResult ldapCreated = mockMvc.perform(post("/api/v1/iam/login-channels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"CAMPUS_LDAP","name":"校园目录 LDAP","protocol":"LDAP",
                                 "authorizationUrl":"ldaps://ldap.example.edu:636","sortOrder":80}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("CAMPUS_LDAP"))
                .andExpect(jsonPath("$.protocol").value("LDAP"))
                .andExpect(jsonPath("$.authorization_url").value("ldaps://ldap.example.edu:636"))
                .andReturn();
        String ldapId = body(ldapCreated).get("id").asText();

        MvcResult casCreated = mockMvc.perform(post("/api/v1/iam/login-channels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"CAMPUS_CAS","name":"校园统一认证 CAS","protocol":"CAS",
                                 "authorizationUrl":"https://cas.example.edu/cas/login",
                                 "tokenUrl":"https://cas.example.edu/cas/serviceValidate","sortOrder":81}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.protocol").value("CAS"))
                .andExpect(jsonPath("$.token_url").value("https://cas.example.edu/cas/serviceValidate"))
                .andReturn();
        String casId = body(casCreated).get("id").asText();

        MvcResult samlCreated = mockMvc.perform(post("/api/v1/iam/login-channels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"CAMPUS_SAML","name":"校园 SAML2","protocol":"SAML",
                                 "authorizationUrl":"https://idp.example.edu/saml2/sso","sortOrder":82}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.protocol").value("SAML"))
                .andReturn();
        String samlId = body(samlCreated).get("id").asText();

        // 非 LDAP 协议不允许 ldap:// 地址
        mockMvc.perform(post("/api/v1/iam/login-channels")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"BAD_CAS","name":"错误 CAS","protocol":"CAS",
                                 "authorizationUrl":"ldap://cas.example.edu:389"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete("/api/v1/iam/login-channels/{id}", ldapId)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/iam/login-channels/{id}", casId)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/v1/iam/login-channels/{id}", samlId)).andExpect(status().isNoContent());
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsByteArray());
    }
}