package cn.sec.hn.lqedu.console.iam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 组织快照推送契约测试 [TD-7.4.2 / ACR-35]。
 *
 * <p>用本地 HttpServer 模拟 IAM 管理接口，验证 Basic 认证、快照内容、
 * 失败标记和再次调用重试。</p>
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.console.auth.admin-username=test-admin",
        "lqedu.console.auth.admin-password=test-admin"
})
@AutoConfigureMockMvc(addFilters = false)
class OrganizationSyncTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicReference<String> AUTHORIZATION = new AtomicReference<>();
    private static final AtomicReference<String> BODY = new AtomicReference<>();
    private static final AtomicInteger RESPONSE_STATUS = new AtomicInteger(200);
    private static HttpServer iamStub;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        iamStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        iamStub.createContext("/api/admin/iam/organizations", exchange -> {
            AUTHORIZATION.set(exchange.getRequestHeaders().getFirst("Authorization"));
            BODY.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(RESPONSE_STATUS.get(), -1);
            exchange.close();
        });
        iamStub.start();

        Path database = Files.createTempFile("lqedu-org-sync-", ".db");
        registry.add("spring.datasource.url",
                () -> "jdbc:sqlite:" + database + "?journal_mode=WAL&foreign_keys=on");
        registry.add("lqedu.iam.admin-url",
                () -> "http://127.0.0.1:" + iamStub.getAddress().getPort());
        registry.add("lqedu.iam.admin-username", () -> "sync-admin");
        registry.add("lqedu.iam.admin-password", () -> "sync-password");
    }

    @Autowired
    private MockMvc mockMvc;

    @AfterAll
    static void stopStub() {
        if (iamStub != null) {
            iamStub.stop(0);
        }
    }

    @Test
    void pushesSnapshotAndMarksFailedThenRetries() throws Exception {
        MvcResult organization = mockMvc.perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"sync-org\",\"name\":\"同步组织\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String organizationId = body(organization).get("id").asText();

        mockMvc.perform(post("/api/v1/organizations/{id}/domains", organizationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"domain\":\"sync.example.edu\"}"))
                .andExpect(status().isCreated());

        MvcResult idp = mockMvc.perform(post("/api/v1/organizations/{id}/idps", organizationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"飞书主应用","type":"FEISHU","clientId":"cli_sync",
                                 "secret":"app-secret","config":{"tenantKey":"tenant-sync"}}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String idpId = body(idp).get("id").asText();

        RESPONSE_STATUS.set(500);
        mockMvc.perform(post("/api/v1/organizations/sync"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.synced").value(false))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("同步 IAM 失败")));

        String expectedBasic = "Basic " + Base64.getEncoder().encodeToString(
                "sync-admin:sync-password".getBytes(StandardCharsets.UTF_8));
        assertThat(AUTHORIZATION.get()).isEqualTo(expectedBasic);
        JsonNode pushed = JSON.readTree(BODY.get());
        JsonNode pushedOrganization = null;
        for (JsonNode snapshotOrganization : pushed.get("organizations")) {
            if ("sync-org".equals(snapshotOrganization.get("code").asText())) {
                pushedOrganization = snapshotOrganization;
                break;
            }
        }
        assertThat(pushedOrganization).isNotNull();
        assertThat(pushedOrganization.get("code").asText()).isEqualTo("sync-org");
        assertThat(pushedOrganization.get("domains").get(0).get("domain").asText())
                .isEqualTo("sync.example.edu");
        assertThat(pushedOrganization.get("idps").get(0).get("secret").asText())
                .isEqualTo("app-secret");
        assertThat(pushedOrganization.get("idps").get(0).get("isDefault").asBoolean()).isTrue();
        assertThat(pushedOrganization.get("idps").get(0).get("mode").asText()).isEqualTo("REDIRECT");
        assertThat(BODY.get()).doesNotContain("secret_cipher");

        mockMvc.perform(get("/api/v1/organizations/{id}/idps/{idpId}", organizationId, idpId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sync_state").value("FAILED"));

        RESPONSE_STATUS.set(200);
        mockMvc.perform(post("/api/v1/organizations/sync"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.synced").value(true))
                .andExpect(jsonPath("$.organization_count").value(2))
                .andExpect(jsonPath("$.domain_count").value(1))
                .andExpect(jsonPath("$.idp_count").value(1))
                .andExpect(jsonPath("$.synced_at").isNotEmpty());

        mockMvc.perform(get("/api/v1/organizations/{id}/idps/{idpId}", organizationId, idpId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sync_state").value("SYNCED"))
                .andExpect(jsonPath("$.synced_at").isNotEmpty());
    }

    private JsonNode body(MvcResult result) throws Exception {
        return JSON.readTree(result.getResponse().getContentAsByteArray());
    }
}