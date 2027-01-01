package cn.sec.hn.lqedu.console.docker;

import cn.sec.hn.lqedu.common.registry.RegistryManifestReporter;
import cn.sec.hn.lqedu.console.registry.HealthAggregator;
import cn.sec.hn.lqedu.console.registry.RegistryService;
import cn.sec.hn.lqedu.console.registry.ServiceDirectory;
import cn.sec.hn.lqedu.console.service.ServiceCatalogInitializer;
import cn.sec.hn.lqedu.console.service.ServiceProbeClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class DockerServiceDiscoveryTest {

    private static JdbcTemplate createInMemoryDb() {
        SingleConnectionDataSource ds = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE sys_service (
                  id TEXT PRIMARY KEY,
                  app_id TEXT,
                  code TEXT UNIQUE,
                  name TEXT NOT NULL,
                  endpoint TEXT NOT NULL,
                  protocol TEXT NOT NULL DEFAULT 'HTTP',
                  port INTEGER,
                  health_path TEXT NOT NULL DEFAULT '/',
                  description TEXT,
                  enabled INTEGER NOT NULL DEFAULT 0,
                  state TEXT NOT NULL DEFAULT 'UNKNOWN',
                  app_version TEXT,
                  last_checked_at TEXT,
                  last_note TEXT,
                  domain TEXT,
                  tier TEXT,
                  owner TEXT,
                  git_sha TEXT,
                  build_time TEXT,
                  api_prefix TEXT,
                  openapi_url TEXT,
                  health_url TEXT,
                  metrics_url TEXT,
                  event_topics TEXT,
                  manifest_json TEXT,
                  drift_state TEXT NOT NULL DEFAULT 'UNKNOWN',
                  lifecycle TEXT NOT NULL DEFAULT 'ACTIVE',
                  registered_at TEXT,
                  auth_type TEXT NOT NULL DEFAULT 'NONE',
                  auth_username TEXT,
                  auth_secret_cipher TEXT,
                  auth_header TEXT,
                  address_source TEXT NOT NULL DEFAULT 'AUTO',
                  internal_endpoint TEXT,
                  created_at TEXT NOT NULL,
                  updated_at TEXT NOT NULL,
                  version INTEGER NOT NULL DEFAULT 0
                )
                """);
        jdbc.execute("""
                CREATE TABLE sys_service_instance (
                  id TEXT PRIMARY KEY,
                  service_id TEXT NOT NULL,
                  instance_key TEXT NOT NULL,
                  host TEXT,
                  port INTEGER,
                  zone TEXT,
                  version TEXT,
                  nacos_group TEXT,
                  started_at TEXT,
                  last_seen_at TEXT,
                  state TEXT NOT NULL DEFAULT 'UP',
                  health_url TEXT,
                  last_checked_at TEXT,
                  last_latency_ms INTEGER,
                  last_note TEXT,
                  last_seen_source TEXT NOT NULL DEFAULT 'PASSIVE',
                  created_at TEXT NOT NULL,
                  updated_at TEXT NOT NULL,
                  UNIQUE (service_id, instance_key)
                )
                """);
        new ServiceCatalogInitializer(jdbc).ensureCatalog();
        return jdbc;
    }

    @Test
    @SuppressWarnings("unchecked")
    void autoDiscoversServicesFrontendMiddlewareAndRespectsManualLock() throws Exception {
        JdbcTemplate jdbc = createInMemoryDb();
        ServiceDirectory directory = new ServiceDirectory(jdbc, null);
        RegistryService registry = new RegistryService(jdbc, directory, new ServiceProbeClient(), new HealthAggregator(jdbc), 30);

        // 模拟运维将 gateway 手工锁定到外部地址，验证自动发现绝不覆盖
        jdbc.update("UPDATE sys_service SET endpoint = 'http://10.99.0.10:8080', address_source = 'MANUAL' WHERE code = 'gateway'");

        AtomicReference<String> containersJson = new AtomicReference<>("""
                [
                  {
                    "Id": "iam111111111aaa",
                    "Names": ["/forge-ai-lab-iam-1"],
                    "Image": "lqedu-iam:0.1.0",
                    "State": "running",
                    "Labels": {"com.docker.compose.project": "forge-ai-lab", "com.docker.compose.service": "iam"},
                    "NetworkSettings": {
                      "Networks": {
                        "forge-ai-lab_lqedu-internal": {"IPAddress": "172.20.0.11"},
                        "forge-ai-lab_lqedu-host-link": {"IPAddress": "172.21.0.11"}
                      }
                    }
                  },
                  {
                    "Id": "iam222222222bbb",
                    "Names": ["/forge-ai-lab-iam-2"],
                    "Image": "lqedu-iam:0.1.0",
                    "State": "running",
                    "Labels": {"com.docker.compose.project": "forge-ai-lab", "com.docker.compose.service": "iam"},
                    "NetworkSettings": {
                      "Networks": {
                        "forge-ai-lab_lqedu-internal": {"IPAddress": "172.20.0.12"},
                        "forge-ai-lab_lqedu-host-link": {"IPAddress": "172.21.0.12"}
                      }
                    }
                  },
                  {
                    "Id": "gw1111111111ccc",
                    "Names": ["/forge-ai-lab-gateway-1"],
                    "Image": "lqedu-gateway:0.1.0",
                    "State": "running",
                    "Labels": {"com.docker.compose.project": "forge-ai-lab", "com.docker.compose.service": "gateway"},
                    "NetworkSettings": {
                      "Networks": {
                        "forge-ai-lab_lqedu-host-link": {"IPAddress": "172.21.0.10"}
                      }
                    }
                  },
                  {
                    "Id": "fe1111111111ddd",
                    "Names": ["/forge-ai-lab-frontend-1"],
                    "Image": "lqedu-frontend:0.1.0",
                    "State": "running",
                    "Labels": {"com.docker.compose.project": "forge-ai-lab", "com.docker.compose.service": "frontend"},
                    "NetworkSettings": {
                      "Networks": {
                        "forge-ai-lab_lqedu-host-link": {"IPAddress": "172.21.0.20"}
                      }
                    }
                  },
                  {
                    "Id": "rds111111111eee",
                    "Names": ["/forge-ai-lab-redis-1"],
                    "Image": "redis:7-alpine",
                    "State": "running",
                    "Labels": {"com.docker.compose.project": "forge-ai-lab", "com.docker.compose.service": "redis"},
                    "NetworkSettings": {
                      "Networks": {
                        "forge-ai-lab_lqedu-host-link": {"IPAddress": "172.21.0.30"}
                      }
                    }
                  },
                  {
                    "Id": "rmq111111111fff",
                    "Names": ["/forge-ai-lab-rabbitmq-1"],
                    "Image": "rabbitmq:4-management-alpine",
                    "State": "running",
                    "Labels": {"com.docker.compose.project": "forge-ai-lab", "com.docker.compose.service": "rabbitmq"},
                    "NetworkSettings": {
                      "Networks": {
                        "forge-ai-lab_lqedu-host-link": {"IPAddress": "172.21.0.31"}
                      }
                    }
                  }
                ]
                """);

        HttpServer mockDocker = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockDocker.createContext("/version", exchange -> {
            byte[] out = "{\"ApiVersion\":\"1.43\",\"MinAPIVersion\":\"1.12\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        mockDocker.createContext("/v1.43/containers/json", exchange -> {
            byte[] out = containersJson.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        mockDocker.start();

        try {
            DockerEngineClient client = new DockerEngineClient(
                    true, "/nonexistent.sock", "http://127.0.0.1:" + mockDocker.getAddress().getPort());
            DockerServiceDiscoveryService discovery = new DockerServiceDiscoveryService(
                    client, jdbc, registry, "forge-ai-lab");

            Map<String, Object> summary = discovery.syncFromContainers();
            assertThat(summary.get("connected")).isEqualTo(true);
            assertThat(summary.get("syncedServices")).isEqualTo(3); // iam, gateway, teaching-web
            assertThat(summary.get("syncedInstances")).isEqualTo(4); // iam x2, gateway x1, teaching-web x1

            // 1. IAM 自动填入优先网段 lqedu-host-link IP (172.21.0.11) 与容器内网 DNS (http://iam:8081)
            Map<String, Object> iam = jdbc.queryForMap(
                    "SELECT endpoint, internal_endpoint, address_source, state, drift_state FROM sys_service WHERE code = 'iam'");
            assertThat(iam.get("endpoint")).isEqualTo("http://172.21.0.11:8081");
            assertThat(iam.get("internal_endpoint")).isEqualTo("http://iam:8081");
            assertThat(iam.get("address_source")).isEqualTo("AUTO");
            assertThat(iam.get("state")).isEqualTo("UP");
            assertThat(iam.get("drift_state")).isEqualTo("IN_SYNC");

            // 2. Next.js frontend 自动映射到 teaching-web
            Map<String, Object> fe = jdbc.queryForMap(
                    "SELECT endpoint, internal_endpoint, state FROM sys_service WHERE code = 'teaching-web'");
            assertThat(fe.get("endpoint")).isEqualTo("http://172.21.0.20:3000");
            assertThat(fe.get("internal_endpoint")).isEqualTo("http://frontend:3000");
            assertThat(fe.get("state")).isEqualTo("UP");

            // 3. MANUAL 锁定的 gateway 保留手工地址，但同步内网 DNS 与实例
            Map<String, Object> gw = jdbc.queryForMap(
                    "SELECT endpoint, internal_endpoint, address_source FROM sys_service WHERE code = 'gateway'");
            assertThat(gw.get("endpoint")).isEqualTo("http://10.99.0.10:8080");
            assertThat(gw.get("internal_endpoint")).isEqualTo("http://gateway:8080");
            assertThat(gw.get("address_source")).isEqualTo("MANUAL");

            // 4. Redis / RabbitMQ 自动零端口暴露发现
            assertThat(discovery.discoverMiddleware("REDIS")).isPresent();
            assertThat(discovery.discoverMiddleware("REDIS").get().host()).isEqualTo("172.21.0.30");
            assertThat(discovery.discoverMiddleware("REDIS").get().port()).isEqualTo(6379);
            assertThat(discovery.discoverMiddleware("RABBITMQ")).isPresent();
            assertThat(discovery.discoverMiddleware("RABBITMQ").get().host()).isEqualTo("172.21.0.31");
            assertThat(discovery.discoverMiddleware("RABBITMQ").get().port()).isEqualTo(15672);

            // 5. 多副本 instanceKey 唯一性验证
            assertThat(RegistryManifestReporter.buildInstanceKey("iam", "a1b2c3d4e5f6", 8081))
                    .isNotEqualTo(RegistryManifestReporter.buildInstanceKey("iam", "f6e5d4c3b2a1", 8081));

            // 6. 故障顶替后旧副本停机、新副本 IP 秒级切换为主地址
            containersJson.set("""
                    [
                      {
                        "Id": "iam333333333new",
                        "Names": ["/forge-ai-lab-iam-failover-abc"],
                        "Image": "lqedu-iam:0.1.0",
                        "State": "running",
                        "Labels": {"com.docker.compose.project": "forge-ai-lab", "com.docker.compose.service": "iam"},
                        "NetworkSettings": {
                          "Networks": {
                            "forge-ai-lab_lqedu-host-link": {"IPAddress": "172.21.0.99"}
                          }
                        }
                      }
                    ]
                    """);
            discovery.syncFromContainers();
            Map<String, Object> iamAfter = jdbc.queryForMap("SELECT endpoint, state FROM sys_service WHERE code = 'iam'");
            assertThat(iamAfter.get("endpoint")).isEqualTo("http://172.21.0.99:8081");
            assertThat(iamAfter.get("state")).isEqualTo("UP");
            List<Map<String, Object>> downOld = jdbc.queryForList(
                    "SELECT state FROM sys_service_instance WHERE instance_key = 'docker:iam:iam111111111'");
            assertThat(downOld).hasSize(1);
            assertThat(downOld.get(0).get("state")).isEqualTo("DOWN");
        } finally {
            mockDocker.stop(0);
        }
    }
}
