package cn.sec.hn.lqedu.console.docker;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnixDomainSocketAddress;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 轻量零 JNI 依赖 Docker Engine HTTP 客户端（跨架构兼容 x86_64 / aarch64 / loongarch64）：
 * 1) 兼容 Ubuntu / Debian / Rocky Linux / openEuler / 银河麒麟 V11 多路径 Unix Socket 自动发现
 *    （/var/run/docker.sock -> /run/docker.sock -> /var/run/docker/docker.sock -> Podman 兼容 Socket）；
 * 2) 自动调用 GET /version 协商兼容 API 版本（覆盖 openEuler docker-engine 18.09 v1.39 至 Docker 28+ 及 Podman）；
 * 3) 同时支持 HTTP/TCP 端点（lqedu.docker.http-url），便于 KYSEC/SELinux 隔离代理与单元测试。
 */
@Component
public class DockerEngineClient {

    public record RawResponse(int statusCode, byte[] body) {
        public String bodyText() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    private static final double MIN_CLIENT_API = 1.39;
    private static final double MAX_CLIENT_API = 1.47;
    private static final long SOCKET_TIMEOUT_MS = 20_000L;

    private static final List<String> FALLBACK_SOCKETS = List.of(
            "/var/run/docker.sock",
            "/run/docker.sock",
            "/var/run/docker/docker.sock",
            "/run/podman/podman.sock",
            "/var/run/podman/podman.sock"
    );

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();
    private final boolean enabled;
    private final String configuredSocketPath;
    private final String httpUrl;

    private volatile String negotiatedApiPrefix;
    private volatile String detectedServerApiVersion;
    private volatile String detectedEnginePlatform;
    private volatile boolean versionProbed;

    @Autowired
    public DockerEngineClient(
            @Value("${lqedu.docker.control-enabled:${LQEDU_DOCKER_CONTROL_ENABLED:true}}") boolean enabled,
            @Value("${lqedu.docker.socket:${LQEDU_DOCKER_SOCKET:/var/run/docker.sock}}") String socketPath,
            @Value("${lqedu.docker.http-url:${LQEDU_DOCKER_HTTP_URL:}}") String httpUrl
    ) {
        this.enabled = enabled;
        this.configuredSocketPath = (socketPath == null || socketPath.isBlank())
                ? "/var/run/docker.sock" : socketPath.trim();
        this.httpUrl = httpUrl == null ? "" : httpUrl.trim().replaceAll("/+$", "");
    }

    public boolean isEnabled() {
        return enabled;
    }

    public List<String> candidateSockets() {
        Set<String> ordered = new LinkedHashSet<>();
        ordered.add(configuredSocketPath);
        ordered.addAll(FALLBACK_SOCKETS);
        return new ArrayList<>(ordered);
    }

    public String resolveActiveSocketPath() {
        for (String candidate : candidateSockets()) {
            try {
                if (Files.exists(Path.of(candidate))) {
                    return candidate;
                }
            } catch (Exception ignored) {
            }
        }
        return configuredSocketPath;
    }

    public boolean isIsuladOnlyDetected() {
        if (!httpUrl.isEmpty() || isSocketAvailable()) {
            return false;
        }
        try {
            return Files.exists(Path.of("/var/run/isulad.sock"));
        } catch (Exception ignored) {
            return false;
        }
    }

    public String detectRuntimeType() {
        if (!httpUrl.isEmpty()) {
            return "http-tcp";
        }
        String active = resolveActiveSocketPath();
        if (Files.exists(Path.of(active))) {
            if (active.toLowerCase(Locale.ROOT).contains("podman")) {
                return "podman-compat";
            }
            if (detectedEnginePlatform != null && detectedEnginePlatform.toLowerCase(Locale.ROOT).contains("podman")) {
                return "podman-compat";
            }
            return "docker";
        }
        return isIsuladOnlyDetected() ? "isulad-unsupported" : "unavailable";
    }

    public String endpointDescriptor() {
        if (!httpUrl.isEmpty()) {
            return httpUrl;
        }
        return "unix://" + resolveActiveSocketPath();
    }

    public boolean isSocketAvailable() {
        if (!enabled) {
            return false;
        }
        if (!httpUrl.isEmpty()) {
            return true;
        }
        for (String candidate : candidateSockets()) {
            try {
                if (Files.exists(Path.of(candidate))) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    public Map<String, Object> runtimeDiagnostics() {
        Map<String, Object> diag = new LinkedHashMap<>();
        diag.put("containerRuntime", detectRuntimeType());
        diag.put("activeEndpoint", endpointDescriptor());
        diag.put("configuredSocket", configuredSocketPath);
        diag.put("candidateSockets", candidateSockets());
        diag.put("negotiatedApiVersion", negotiatedApiPrefix != null && negotiatedApiPrefix.startsWith("/v")
                ? negotiatedApiPrefix.substring(2) : "auto");
        diag.put("serverApiVersion", detectedServerApiVersion != null ? detectedServerApiVersion : "unknown");
        diag.put("enginePlatform", detectedEnginePlatform != null ? detectedEnginePlatform : "");
        diag.put("isuladDetected", isIsuladOnlyDetected());
        return diag;
    }

    public Map<String, Object> version() throws IOException {
        RawResponse resp = rawRequest("GET", "/version", null);
        ensureSuccess(resp, "读取 Docker Engine 版本失败");
        return mapper.readValue(resp.body(), new TypeReference<>() {});
    }

    public Map<String, Object> info() throws IOException {
        RawResponse resp = request("GET", "/info", null);
        ensureSuccess(resp, "读取 Docker Engine 信息失败");
        return mapper.readValue(resp.body(), new TypeReference<>() {});
    }

    public List<Map<String, Object>> listContainers() throws IOException {
        RawResponse resp = request("GET", "/containers/json?all=true", null);
        ensureSuccess(resp, "查询 Docker 容器列表失败");
        return mapper.readValue(resp.body(), new TypeReference<>() {});
    }

    public Map<String, Object> inspectContainer(String containerId) throws IOException {
        RawResponse resp = request("GET", "/containers/" + enc(containerId) + "/json", null);
        ensureSuccess(resp, "检查容器配置失败");
        return mapper.readValue(resp.body(), new TypeReference<>() {});
    }

    public String createContainer(String containerName, Map<String, Object> createSpec) throws IOException {
        byte[] payload = mapper.writeValueAsBytes(createSpec);
        String path = (containerName == null || containerName.isBlank())
                ? "/containers/create"
                : "/containers/create?name=" + enc(containerName.trim());
        RawResponse resp = request("POST", path, payload);
        ensureSuccess(resp, "创建新容器失败");
        Map<String, Object> body = mapper.readValue(resp.body(), new TypeReference<>() {});
        Object id = body.get("Id");
        if (id == null || String.valueOf(id).isBlank()) {
            throw new IOException("Docker Engine 未返回新容器 ID");
        }
        return String.valueOf(id);
    }

    public void renameContainer(String containerId, String newName) throws IOException {
        RawResponse resp = request("POST", "/containers/" + enc(containerId) + "/rename?name=" + enc(newName), null);
        if (resp.statusCode() != 204 && resp.statusCode() != 200) {
            throw new IOException("重命名容器失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public void disconnectNetwork(String networkName, String containerId) throws IOException {
        byte[] payload = mapper.writeValueAsBytes(Map.of("Container", containerId, "Force", true));
        RawResponse resp = request("POST", "/networks/" + enc(networkName) + "/disconnect", payload);
        if (resp.statusCode() != 200 && resp.statusCode() != 204 && resp.statusCode() != 404) {
            throw new IOException("断开容器网络失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public void removeContainer(String containerId, boolean force) throws IOException {
        RawResponse resp = request("DELETE", "/containers/" + enc(containerId) + "?force=" + force + "&v=true", null);
        if (resp.statusCode() != 204 && resp.statusCode() != 200) {
            throw new IOException("删除容器失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public List<Map<String, Object>> listNetworks() throws IOException {
        RawResponse resp = request("GET", "/networks", null);
        ensureSuccess(resp, "查询 Docker 网络列表失败");
        return mapper.readValue(resp.body(), new TypeReference<>() {});
    }

    public void startContainer(String containerId) throws IOException {
        RawResponse resp = request("POST", "/containers/" + enc(containerId) + "/start", null);
        if (resp.statusCode() != 204 && resp.statusCode() != 304 && resp.statusCode() != 200) {
            throw new IOException("启动容器失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public void stopContainer(String containerId, int timeoutSeconds) throws IOException {
        RawResponse resp = request("POST", "/containers/" + enc(containerId) + "/stop?t=" + Math.max(1, timeoutSeconds), null);
        if (resp.statusCode() != 204 && resp.statusCode() != 304 && resp.statusCode() != 200) {
            throw new IOException("停止容器失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public void restartContainer(String containerId, int timeoutSeconds) throws IOException {
        RawResponse resp = request("POST", "/containers/" + enc(containerId) + "/restart?t=" + Math.max(1, timeoutSeconds), null);
        if (resp.statusCode() != 204 && resp.statusCode() != 200) {
            throw new IOException("重启容器失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public String containerLogs(String containerId, int tail) throws IOException {
        int safeTail = Math.max(10, Math.min(tail, 500));
        RawResponse resp = request("GET", "/containers/" + enc(containerId)
                + "/logs?stdout=true&stderr=true&timestamps=true&tail=" + safeTail, null);
        ensureSuccess(resp, "拉取容器日志失败");
        return stripDockerLogHeaders(resp.body());
    }

    RawResponse request(String method, String path, byte[] jsonBody) throws IOException {
        ensureApiVersionNegotiated();
        String prefix = negotiatedApiPrefix == null ? "" : negotiatedApiPrefix;
        try {
            return rawRequest(method, prefix + path, jsonBody);
        } catch (IOException ex) {
            // 连接异常时重置版本探测状态，待宿主机 Docker 重启后自动重新协商
            versionProbed = false;
            negotiatedApiPrefix = "";
            throw ex;
        }
    }

    private void ensureApiVersionNegotiated() {
        if (versionProbed) {
            return;
        }
        synchronized (this) {
            if (versionProbed) {
                return;
            }
            try {
                RawResponse resp = rawRequest("GET", "/version", null);
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    Map<String, Object> body = mapper.readValue(resp.body(), new TypeReference<>() {});
                    String serverApi = body.get("ApiVersion") == null ? "" : String.valueOf(body.get("ApiVersion")).trim();
                    String minApi = body.get("MinAPIVersion") == null ? "" : String.valueOf(body.get("MinAPIVersion")).trim();
                    if (body.get("Platform") instanceof Map<?, ?> pm && pm.get("Name") != null) {
                        detectedEnginePlatform = String.valueOf(pm.get("Name"));
                    }
                    detectedServerApiVersion = serverApi.isEmpty() ? null : serverApi;
                    negotiatedApiPrefix = negotiateApiPrefix(serverApi, minApi);
                } else {
                    negotiatedApiPrefix = "";
                }
            } catch (Exception ignored) {
                negotiatedApiPrefix = "";
            } finally {
                versionProbed = true;
            }
        }
    }

    /**
     * 动态协商兼容的 Docker Engine API 前缀：
     * - openEuler docker-engine 18.09 (1.39) -> /v1.39
     * - 银河麒麟 V11 / Podman 4.x (1.41) -> /v1.41
     * - Ubuntu/Debian/Rocky Docker 24~27 (1.43~1.47) -> /v1.43~/v1.47
     * - 未来更高版本引擎（如 ApiVersion=1.50, MinAPIVersion=1.44）-> /v1.47（确保位于 [min, max] 内）
     */
    static String negotiateApiPrefix(String serverApiVersion, String minApiVersion) {
        Double server = parseApiNumber(serverApiVersion);
        if (server == null) {
            return "";
        }
        Double min = parseApiNumber(minApiVersion);
        double target = Math.min(server, MAX_CLIENT_API);
        if (min != null && target < min) {
            target = Math.min(server, min);
        }
        if (target < MIN_CLIENT_API && server >= MIN_CLIENT_API) {
            target = MIN_CLIENT_API;
        }
        return String.format(Locale.ROOT, "/v%.2f", target);
    }

    private static Double parseApiNumber(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Double.parseDouble(raw.trim().replaceFirst("^v", ""));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private RawResponse rawRequest(String method, String path, byte[] jsonBody) throws IOException {
        if (!httpUrl.isEmpty()) {
            return requestOverHttp(method, path, jsonBody);
        }
        return requestOverUnixSocket(method, path, jsonBody);
    }

    private RawResponse requestOverHttp(String method, String path, byte[] jsonBody) throws IOException {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(httpUrl + path))
                    .timeout(Duration.ofSeconds(20));
            if ("POST".equalsIgnoreCase(method)) {
                if (jsonBody != null && jsonBody.length > 0) {
                    builder.header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofByteArray(jsonBody));
                } else {
                    builder.POST(HttpRequest.BodyPublishers.noBody());
                }
            } else if ("DELETE".equalsIgnoreCase(method)) {
                builder.DELETE();
            } else {
                builder.GET();
            }
            HttpResponse<byte[]> resp = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            return new RawResponse(resp.statusCode(), resp.body());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Docker HTTP 请求中断", ex);
        }
    }

    private RawResponse requestOverUnixSocket(String method, String path, byte[] jsonBody) throws IOException {
        String activeSocket = resolveActiveSocketPath();
        Path sock = Path.of(activeSocket);
        if (!Files.exists(sock)) {
            if (isIsuladOnlyDetected()) {
                throw new IOException("检测到 openEuler iSulad（/var/run/isulad.sock），请安装启用 docker-engine 或 podman.socket 兼容接口（可运行 scripts/setup-host-docker-compat.sh）");
            }
            throw new IOException("未检测到宿主机 Docker/Podman Socket（已依次探测 " + candidateSockets() + "）");
        }
        try (SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
             Selector selector = Selector.open()) {
            channel.connect(UnixDomainSocketAddress.of(sock));

            StringBuilder header = new StringBuilder();
            header.append(method).append(" ").append(path).append(" HTTP/1.1\r\n")
                    .append("Host: localhost\r\n")
                    .append("User-Agent: lqedu-console-api/0.1.0\r\n");
            if (jsonBody != null && jsonBody.length > 0) {
                header.append("Content-Type: application/json\r\n")
                        .append("Content-Length: ").append(jsonBody.length).append("\r\n");
            }
            header.append("Connection: close\r\n\r\n");

            ByteArrayOutputStream reqBytes = new ByteArrayOutputStream();
            reqBytes.write(header.toString().getBytes(StandardCharsets.US_ASCII));
            if (jsonBody != null && jsonBody.length > 0) {
                reqBytes.write(jsonBody);
            }
            ByteBuffer writeBuf = ByteBuffer.wrap(reqBytes.toByteArray());
            while (writeBuf.hasRemaining()) {
                channel.write(writeBuf);
            }

            // 切至非阻塞 + Selector 限时读取，防止 SELinux/KYSEC 或容器守护进程卡死阻塞基座线程
            channel.configureBlocking(false);
            channel.register(selector, SelectionKey.OP_READ);
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            ByteBuffer readBuf = ByteBuffer.allocate(8192);
            long deadline = System.currentTimeMillis() + SOCKET_TIMEOUT_MS;
            while (true) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    throw new IOException("读取宿主机容器引擎响应超时（" + (SOCKET_TIMEOUT_MS / 1000) + "s）");
                }
                int ready = selector.select(Math.min(remaining, 2000L));
                if (ready == 0) {
                    continue;
                }
                selector.selectedKeys().clear();
                int n = channel.read(readBuf);
                if (n == -1) {
                    break;
                }
                if (n > 0) {
                    raw.write(readBuf.array(), 0, n);
                    readBuf.clear();
                }
            }
            return parseHttpResponse(raw.toByteArray());
        }
    }

    static RawResponse parseHttpResponse(byte[] raw) throws IOException {
        int headerEnd = indexOfHeaderEnd(raw);
        if (headerEnd < 0) {
            throw new IOException("Docker Engine 返回了无法解析的 HTTP 响应");
        }
        String headerBlock = new String(raw, 0, headerEnd, StandardCharsets.ISO_8859_1);
        String[] lines = headerBlock.split("\r\n");
        if (lines.length == 0) {
            throw new IOException("Docker Engine 响应状态行为空");
        }
        String[] statusParts = lines[0].split(" ");
        int statusCode = statusParts.length >= 2 ? Integer.parseInt(statusParts[1].trim()) : 500;
        boolean chunked = false;
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].toLowerCase(Locale.ROOT).startsWith("transfer-encoding:")
                    && lines[i].toLowerCase(Locale.ROOT).contains("chunked")) {
                chunked = true;
            }
        }
        byte[] bodyRaw = Arrays.copyOfRange(raw, headerEnd + 4, raw.length);
        byte[] body = chunked ? decodeChunked(bodyRaw) : bodyRaw;
        return new RawResponse(statusCode, body);
    }

    private static int indexOfHeaderEnd(byte[] bytes) {
        for (int i = 0; i <= bytes.length - 4; i++) {
            if (bytes[i] == '\r' && bytes[i + 1] == '\n' && bytes[i + 2] == '\r' && bytes[i + 3] == '\n') {
                return i;
            }
        }
        return -1;
    }

    private static byte[] decodeChunked(byte[] input) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int idx = 0;
        while (idx < input.length) {
            int crlf = -1;
            for (int i = idx; i < input.length - 1; i++) {
                if (input[i] == '\r' && input[i + 1] == '\n') {
                    crlf = i;
                    break;
                }
            }
            if (crlf < 0) break;
            String sizeHex = new String(input, idx, crlf - idx, StandardCharsets.US_ASCII).split(";")[0].trim();
            if (sizeHex.isEmpty()) break;
            int chunkLen = Integer.parseInt(sizeHex, 16);
            idx = crlf + 2;
            if (chunkLen == 0) break;
            int end = Math.min(idx + chunkLen, input.length);
            out.write(input, idx, end - idx);
            idx = end + 2;
        }
        return out.toByteArray();
    }

    static String stripDockerLogHeaders(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return "";
        }
        if (raw.length >= 8 && (raw[0] == 1 || raw[0] == 2 || raw[0] == 0)
                && raw[1] == 0 && raw[2] == 0 && raw[3] == 0) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int pos = 0;
            while (pos + 8 <= raw.length) {
                int len = ((raw[pos + 4] & 0xFF) << 24)
                        | ((raw[pos + 5] & 0xFF) << 16)
                        | ((raw[pos + 6] & 0xFF) << 8)
                        | (raw[pos + 7] & 0xFF);
                pos += 8;
                if (len < 0 || pos + len > raw.length) {
                    return new String(raw, StandardCharsets.UTF_8);
                }
                out.write(raw, pos, len);
                pos += len;
            }
            return out.toString(StandardCharsets.UTF_8);
        }
        return new String(raw, StandardCharsets.UTF_8);
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private void ensureSuccess(RawResponse resp, String msg) throws IOException {
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException(msg + "（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }
}
