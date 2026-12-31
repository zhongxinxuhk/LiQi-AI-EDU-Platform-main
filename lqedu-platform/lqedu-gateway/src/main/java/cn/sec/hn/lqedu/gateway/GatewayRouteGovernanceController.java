package cn.sec.hn.lqedu.gateway;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.server.mvc.config.GatewayMvcProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 网关路由发布守卫与服务目录治理（TD §5.7 / ACR-30 SYS-1010）。
 *
 * <p>硬约束：未在服务目录登记的服务禁止发布网关路由，一律拒绝并返回 {@code SYS-1010}。</p>
 */
@RestController
@RequestMapping("/api/gateway")
public class GatewayRouteGovernanceController {

    public record ServiceRegisterRequest(String serviceCode, String name) {
    }

    public record RoutePublishRequest(String routeId, String serviceCode, String pathPattern, String targetUri) {
    }

    private final GatewayMvcProperties gatewayProperties;
    private final GatewayTokenVersionGuard tokenVersionGuard;
    private final Set<String> registeredServices = ConcurrentHashMap.newKeySet();
    private final Map<String, Map<String, Object>> publishedRoutes = new ConcurrentHashMap<>();

    public GatewayRouteGovernanceController(GatewayMvcProperties gatewayProperties) {
        this(gatewayProperties, null);
    }

    @Autowired
    public GatewayRouteGovernanceController(
            GatewayMvcProperties gatewayProperties,
            GatewayTokenVersionGuard tokenVersionGuard) {
        this.gatewayProperties = gatewayProperties;
        this.tokenVersionGuard = tokenVersionGuard;
        registeredServices.addAll(List.of(
                "iam", "academic", "lab", "audit",
                "scheduler", "provisioner", "node-agent", "console-api"));
    }

    @GetMapping("/services")
    public List<String> listRegisteredServices() {
        return registeredServices.stream().sorted().toList();
    }

    @PostMapping("/services/register")
    public ResponseEntity<Map<String, Object>> registerService(@RequestBody ServiceRegisterRequest req) {
        if (req == null || req.serviceCode() == null || req.serviceCode().isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("code", "SYS-1002", "message", "serviceCode 不能为空"));
        }
        String code = req.serviceCode().trim().toLowerCase(Locale.ROOT);
        registeredServices.add(code);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("serviceCode", code, "registered", true, "at", Instant.now().toString()));
    }

    @GetMapping("/routes")
    public Map<String, Object> listRoutes() {
        List<String> snapshotKeys = new ArrayList<>(gatewayProperties.getRoutesMap().keySet());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("snapshotRoutes", snapshotKeys);
        out.put("publishedRoutes", publishedRoutes.values());
        out.put("registeredServices", listRegisteredServices());
        return out;
    }

    @PostMapping("/routes/publish")
    public ResponseEntity<Map<String, Object>> publishRoute(@RequestBody RoutePublishRequest req) {
        if (req == null || req.serviceCode() == null || req.serviceCode().isBlank()
                || req.pathPattern() == null || req.pathPattern().isBlank()
                || req.targetUri() == null || req.targetUri().isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("code", "SYS-1002", "message", "serviceCode、pathPattern 与 targetUri 不能为空"));
        }
        String code = req.serviceCode().trim().toLowerCase(Locale.ROOT);
        if (!registeredServices.contains(code)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("code", "SYS-1010",
                            "message", "未注册服务禁止发布网关路由：" + code + "（SYS-1010）"));
        }
        String routeId = (req.routeId() == null || req.routeId().isBlank())
                ? code + "-route" : req.routeId().trim();
        Map<String, Object> route = new LinkedHashMap<>();
        route.put("routeId", routeId);
        route.put("serviceCode", code);
        route.put("pathPattern", req.pathPattern().trim());
        route.put("targetUri", req.targetUri().trim());
        route.put("publishedAt", Instant.now().toString());
        publishedRoutes.put(routeId, route);
        return ResponseEntity.status(HttpStatus.CREATED).body(route);
    }

    /**
     * 供 IAM 在账号冻结或角色提权后主动触发网关令牌缓存失效，实现毫秒级踢下线。
     */
    @PostMapping("/token-version/evict/{userId}")
    public ResponseEntity<Map<String, Object>> evictTokenVersion(@PathVariable String userId) {
        if (tokenVersionGuard != null) {
            tokenVersionGuard.evict(userId);
        }
        return ResponseEntity.ok(Map.of("evicted", true, "userId", userId));
    }
}
