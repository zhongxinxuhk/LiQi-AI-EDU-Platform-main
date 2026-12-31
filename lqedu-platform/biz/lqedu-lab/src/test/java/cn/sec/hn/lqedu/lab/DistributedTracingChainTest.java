package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.LqeduLabApplication;
import cn.sec.hn.lqedu.common.tracing.OtlpSpanExporter;
import cn.sec.hn.lqedu.common.tracing.TraceContext;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ACR-31 分布式链路追踪验收测试：
 * 验证一次实验启动可将同一 W3C traceId 贯通 lqedu-gateway -> lqedu-lab -> lqedu-scheduler
 * -> lqedu-provisioner -> lqedu-node-agent 与 lqedu-audit 共 6 个服务，
 * 并向 Tempo OTLP/HTTP（POST /v1/traces）上报完整父子 Span 树。
 */
@SpringBootTest(classes = LqeduLabApplication.class, properties = {
        "spring.application.name=lqedu-lab",
        "spring.datasource.url=jdbc:h2:mem:lab_tracing;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "lqedu.tracing.enabled=true",
        "lqedu.tracing.sync-export=true",
        "lqedu.lab.audit-enabled=true"
})
@AutoConfigureMockMvc
class DistributedTracingChainTest {

    record CapturedSpan(String serviceName, String traceId, String spanId, String parentSpanId, String name) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<CapturedSpan> TEMPO_SPANS = new CopyOnWriteArrayList<>();

    private static HttpServer tempoServer;
    private static HttpServer downstreamServer;
    private static String tempoUrl;
    private static String downstreamBaseUrl;

    @BeforeAll
    static void startMockServers() throws Exception {
        // 1. Mock Grafana Tempo OTLP/HTTP receiver (/v1/traces)
        tempoServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        tempoServer.createContext("/v1/traces", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            JsonNode root = JSON.readTree(body);
            for (JsonNode rs : root.path("resourceSpans")) {
                String svc = "unknown";
                for (JsonNode attr : rs.path("resource").path("attributes")) {
                    if ("service.name".equals(attr.path("key").asText())) {
                        svc = attr.path("value").path("stringValue").asText();
                    }
                }
                for (JsonNode ss : rs.path("scopeSpans")) {
                    for (JsonNode sp : ss.path("spans")) {
                        TEMPO_SPANS.add(new CapturedSpan(
                                svc,
                                sp.path("traceId").asText(),
                                sp.path("spanId").asText(),
                                sp.path("parentSpanId").asText(""),
                                sp.path("name").asText()));
                    }
                }
            }
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        tempoServer.start();
        tempoUrl = "http://127.0.0.1:" + tempoServer.getAddress().getPort() + "/v1/traces";

        // 2. Downstream microservices: lqedu-scheduler -> lqedu-provisioner -> lqedu-node-agent + lqedu-audit
        OtlpSpanExporter schedulerExporter = new OtlpSpanExporter("lqedu-scheduler", tempoUrl, true);
        OtlpSpanExporter provisionerExporter = new OtlpSpanExporter("lqedu-provisioner", tempoUrl, true);
        OtlpSpanExporter nodeAgentExporter = new OtlpSpanExporter("lqedu-node-agent", tempoUrl, true);
        OtlpSpanExporter auditExporter = new OtlpSpanExporter("lqedu-audit", tempoUrl, true);

        downstreamServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        downstreamServer.createContext("/api/scheduler/jobs", exchange -> {
            String incomingTp = exchange.getRequestHeaders().getFirst(TraceContext.TRACEPARENT_HEADER);
            TraceContext schedCtx = TraceContext.fromIncoming(incomingTp, null);
            exportSpan(schedulerExporter, schedCtx, "POST /api/scheduler/jobs", 2);

            // Simulate async queue handoff preserving schedCtx.toTraceparent() -> provisioner -> node-agent
            TraceContext provCtx = TraceContext.fromIncoming(schedCtx.toTraceparent(), schedCtx.requestId());
            exportSpan(provisionerExporter, provCtx, "provisioner.provisionClaimedJob", 5);

            TraceContext agentCtx = TraceContext.fromIncoming(provCtx.toTraceparent(), provCtx.requestId());
            exportSpan(nodeAgentExporter, agentCtx, "POST /api/agent/workloads/launch", 2);

            UUID jobId = UUID.randomUUID();
            byte[] resp = ("{\"id\":\"" + jobId + "\",\"status\":\"QUEUED\",\"nodeId\":\"node-01\",\"poolId\":\"pool-gpu\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set(TraceContext.TRACEPARENT_HEADER, schedCtx.toTraceparent());
            exchange.sendResponseHeaders(201, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });

        downstreamServer.createContext("/api/admin/audit/events", exchange -> {
            String incomingTp = exchange.getRequestHeaders().getFirst(TraceContext.TRACEPARENT_HEADER);
            TraceContext auditCtx = TraceContext.fromIncoming(incomingTp, null);
            exportSpan(auditExporter, auditCtx, "POST /api/admin/audit/events", 2);
            exchange.getResponseHeaders().set(TraceContext.TRACEPARENT_HEADER, auditCtx.toTraceparent());
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });

        downstreamServer.start();
        downstreamBaseUrl = "http://127.0.0.1:" + downstreamServer.getAddress().getPort();
    }

    @AfterAll
    static void stopMockServers() {
        if (downstreamServer != null) {
            downstreamServer.stop(0);
        }
        if (tempoServer != null) {
            tempoServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("lqedu.tracing.otlp-endpoint", () -> tempoUrl);
        registry.add("lqedu.lab.scheduler-url", () -> downstreamBaseUrl);
        registry.add("lqedu.lab.audit-url", () -> downstreamBaseUrl);
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("ACR-31：一次实验启动在 Tempo 串起 6 个服务（gateway/lab/scheduler/provisioner/node-agent/audit）的同一条 trace")
    void labStartPropagatesSingleTraceAcrossSixServicesToTempo() throws Exception {
        TEMPO_SPANS.clear();

        // Pick a pre-seeded lab template
        MvcResult listRes = mockMvc.perform(get("/api/labs/templates"))
                .andExpect(status().isOk())
                .andReturn();
        String templateId = JSON.readTree(listRes.getResponse().getContentAsString()).get(0).path("id").asText();
        TEMPO_SPANS.clear();

        // 1. Entry root span at lqedu-gateway
        OtlpSpanExporter gatewayExporter = new OtlpSpanExporter("lqedu-gateway", tempoUrl, true);
        TraceContext gatewayCtx = TraceContext.fromIncoming(null, "req-acr31-e2e");
        exportSpan(gatewayExporter, gatewayCtx, "POST /api/labs/templates/{id}/start", 2);

        // 2. Call real lqedu-lab through TracingServletFilter -> HttpLabSchedulerClient + HttpLabAuditClient
        UUID studentId = UUID.randomUUID();
        MvcResult startRes = mockMvc.perform(post("/api/labs/templates/{id}/start", templateId)
                        .header(TraceContext.TRACEPARENT_HEADER, gatewayCtx.toTraceparent())
                        .header(TraceContext.REQUEST_ID_HEADER, gatewayCtx.requestId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + studentId + "\",\"priority\":70}"))
                .andExpect(status().isAccepted())
                .andExpect(header().exists(TraceContext.TRACEPARENT_HEADER))
                .andReturn();

        String respTraceparent = startRes.getResponse().getHeader(TraceContext.TRACEPARENT_HEADER);
        assertThat(respTraceparent).startsWith("00-" + gatewayCtx.traceId() + "-");

        // 3. Verify Tempo received spans from >= 5 (specifically all 6!) distinct services sharing the exact traceId
        List<CapturedSpan> traceSpans = TEMPO_SPANS.stream()
                .filter(s -> gatewayCtx.traceId().equals(s.traceId()))
                .toList();
        Set<String> services = traceSpans.stream().map(CapturedSpan::serviceName).collect(Collectors.toSet());

        assertThat(services)
                .as("Tempo 应汇聚 >= 5 个服务的同一条链路")
                .hasSizeGreaterThanOrEqualTo(5)
                .containsExactlyInAnyOrder(
                        "lqedu-gateway",
                        "lqedu-lab",
                        "lqedu-scheduler",
                        "lqedu-audit",
                        "lqedu-provisioner",
                        "lqedu-node-agent");

        // 4. Verify unbroken parentSpanId -> spanId tree
        Map<String, CapturedSpan> byService = traceSpans.stream()
                .collect(Collectors.toMap(CapturedSpan::serviceName, s -> s, (a, b) -> a));
        assertThat(byService.get("lqedu-lab").parentSpanId()).isEqualTo(byService.get("lqedu-gateway").spanId());
        assertThat(byService.get("lqedu-scheduler").parentSpanId()).isEqualTo(byService.get("lqedu-lab").spanId());
        assertThat(byService.get("lqedu-audit").parentSpanId()).isEqualTo(byService.get("lqedu-lab").spanId());
        assertThat(byService.get("lqedu-provisioner").parentSpanId()).isEqualTo(byService.get("lqedu-scheduler").spanId());
        assertThat(byService.get("lqedu-node-agent").parentSpanId()).isEqualTo(byService.get("lqedu-provisioner").spanId());
    }

    private static void exportSpan(OtlpSpanExporter exporter, TraceContext ctx, String name, int kind) {
        long start = Instant.now().getEpochSecond() * 1_000_000_000L;
        exporter.export(new OtlpSpanExporter.SpanRecord(
                exporter.serviceName(),
                ctx.traceId(),
                ctx.spanId(),
                ctx.parentSpanId(),
                name,
                kind,
                start,
                start + 1_000_000L,
                200,
                Map.of("lqedu.test", "acr-31")));
    }
}
