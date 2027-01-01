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
import java.net.UnixDomainSocketAddress;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 轻量零依赖 Docker Engine HTTP 客户端：
 * 1) 生产默认直连宿主机 Unix Domain Socket（/var/run/docker.sock），无需在基座容器内安装 docker CLI；
 * 2) 也支持配置 HTTP/TCP 端点（lqedu.docker.http-url），便于远程 Docker Socket Proxy 与集成单测。
 */
@Component
public class DockerEngineClient {

    public record RawResponse(int statusCode, byte[] body) {
        public String bodyText() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();
    private final boolean enabled;
    private final String socketPath;
    private final String httpUrl;

    @Autowired
    public DockerEngineClient(
            @Value("${lqedu.docker.control-enabled:${LQEDU_DOCKER_CONTROL_ENABLED:true}}") boolean enabled,
            @Value("${lqedu.docker.socket:${LQEDU_DOCKER_SOCKET:/var/run/docker.sock}}") String socketPath,
            @Value("${lqedu.docker.http-url:${LQEDU_DOCKER_HTTP_URL:}}") String httpUrl
    ) {
        this.enabled = enabled;
        this.socketPath = socketPath == null ? "/var/run/docker.sock" : socketPath.trim();
        this.httpUrl = httpUrl == null ? "" : httpUrl.trim().replaceAll("/+$", "");
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String endpointDescriptor() {
        if (!httpUrl.isEmpty()) {
            return httpUrl;
        }
        return "unix://" + socketPath;
    }

    public boolean isSocketAvailable() {
        if (!enabled) {
            return false;
        }
        if (!httpUrl.isEmpty()) {
            return true;
        }
        return Files.exists(Path.of(socketPath));
    }

    public Map<String, Object> info() throws IOException {
        RawResponse resp = request("GET", "/info");
        ensureSuccess(resp, "读取 Docker Engine 信息失败");
        return mapper.readValue(resp.body(), new TypeReference<>() {});
    }

    public List<Map<String, Object>> listContainers() throws IOException {
        RawResponse resp = request("GET", "/containers/json?all=true");
        ensureSuccess(resp, "查询 Docker 容器列表失败");
        return mapper.readValue(resp.body(), new TypeReference<>() {});
    }

    public List<Map<String, Object>> listNetworks() throws IOException {
        RawResponse resp = request("GET", "/networks");
        ensureSuccess(resp, "查询 Docker 网络列表失败");
        return mapper.readValue(resp.body(), new TypeReference<>() {});
    }

    public void startContainer(String containerId) throws IOException {
        RawResponse resp = request("POST", "/containers/" + containerId + "/start");
        if (resp.statusCode() != 204 && resp.statusCode() != 304 && resp.statusCode() != 200) {
            throw new IOException("启动容器失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public void stopContainer(String containerId, int timeoutSeconds) throws IOException {
        RawResponse resp = request("POST", "/containers/" + containerId + "/stop?t=" + Math.max(1, timeoutSeconds));
        if (resp.statusCode() != 204 && resp.statusCode() != 304 && resp.statusCode() != 200) {
            throw new IOException("停止容器失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public void restartContainer(String containerId, int timeoutSeconds) throws IOException {
        RawResponse resp = request("POST", "/containers/" + containerId + "/restart?t=" + Math.max(1, timeoutSeconds));
        if (resp.statusCode() != 204 && resp.statusCode() != 200) {
            throw new IOException("重启容器失败（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }

    public String containerLogs(String containerId, int tail) throws IOException {
        int safeTail = Math.max(10, Math.min(tail, 500));
        RawResponse resp = request("GET", "/containers/" + containerId
                + "/logs?stdout=true&stderr=true&timestamps=true&tail=" + safeTail);
        ensureSuccess(resp, "拉取容器日志失败");
        return stripDockerLogHeaders(resp.body());
    }

    RawResponse request(String method, String path) throws IOException {
        if (!httpUrl.isEmpty()) {
            return requestOverHttp(method, path);
        }
        return requestOverUnixSocket(method, path);
    }

    private RawResponse requestOverHttp(String method, String path) throws IOException {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(httpUrl + path))
                    .timeout(Duration.ofSeconds(15));
            if ("POST".equalsIgnoreCase(method)) {
                builder.POST(HttpRequest.BodyPublishers.noBody());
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

    private RawResponse requestOverUnixSocket(String method, String path) throws IOException {
        Path sock = Path.of(socketPath);
        if (!Files.exists(sock)) {
            throw new IOException("未检测到 Docker Socket：" + socketPath);
        }
        try (SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX)) {
            channel.connect(UnixDomainSocketAddress.of(sock));
            String req = method + " " + path + " HTTP/1.1\r\n"
                    + "Host: localhost\r\n"
                    + "User-Agent: lqedu-console-api/0.1.0\r\n"
                    + "Connection: close\r\n\r\n";
            ByteBuffer writeBuf = ByteBuffer.wrap(req.getBytes(StandardCharsets.US_ASCII));
            while (writeBuf.hasRemaining()) {
                channel.write(writeBuf);
            }

            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            ByteBuffer readBuf = ByteBuffer.allocate(8192);
            int n;
            while ((n = channel.read(readBuf)) != -1) {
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
            if (lines[i].toLowerCase().startsWith("transfer-encoding:")
                    && lines[i].toLowerCase().contains("chunked")) {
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

    /**
     * 剥离 Docker logs 接口返回的 8 字节多路复用帧头（[stream_type, 0, 0, 0, size_be32]）。
     */
    static String stripDockerLogHeaders(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return "";
        }
        // 判断是否为 Docker multiplexed stream（首字节 0/1/2 且 1..3 字节为 0）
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

    private void ensureSuccess(RawResponse resp, String msg) throws IOException {
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException(msg + "（HTTP " + resp.statusCode() + "）：" + resp.bodyText());
        }
    }
}
