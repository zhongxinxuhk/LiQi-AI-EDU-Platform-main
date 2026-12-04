package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.common.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 把浏览器请求原样转发到工作区容器。
 *
 * <p>容器的 Jupyter 以 /api/workspaces/{sessionId}/proxy/jupyter 为 base_url，
 * 因此这里保留完整请求路径，absolute_url 与前端同源。
 */
@Service
public class WorkspaceProxyService {

    private static final Set<String> REQUEST_HOP_HEADERS = Set.of(
            "host", "connection", "content-length", "transfer-encoding", "upgrade",
            "sec-websocket-key", "sec-websocket-version", "sec-websocket-extensions",
            "proxy-connection", "keep-alive", "te", "trailer"
    );
    private static final Set<String> RESPONSE_HOP_HEADERS = Set.of(
            "connection", "content-length", "transfer-encoding", "keep-alive",
            "proxy-authenticate", "proxy-authorization", "te", "trailer", "upgrade"
    );

    private final WorkspaceService workspaceService;
    private final HttpClient httpClient;

    public WorkspaceProxyService(WorkspaceService workspaceService) {
        this.workspaceService = workspaceService;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public ResponseEntity<StreamingResponseBody> forward(UUID sessionId, String tool, HttpServletRequest request) {
        WorkspaceRuntime runtime = workspaceService.requireRuntime(sessionId);
        if (!"jupyter".equals(tool)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该工作区未部署工具：" + tool);
        }

        URI target = targetUri(runtime, request);
        HttpRequest.Builder builder = HttpRequest.newBuilder(target)
                .timeout(Duration.ofMinutes(5));
        copyRequestHeaders(builder, request);

        String method = request.getMethod();
        HttpRequest.BodyPublisher body = ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method))
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofInputStream(() -> {
                    try {
                        return request.getInputStream();
                    } catch (IOException error) {
                        throw new UncheckedIOException(error);
                    }
                });
        builder.method(method, body);

        try {
            HttpResponse<InputStream> response = httpClient.send(
                    builder.build(),
                    HttpResponse.BodyHandlers.ofInputStream()
            );
            HttpHeaders headers = responseHeaders(response);
            headers.set("X-LQEDU-Workspace-Status", "PROXIED");
            return ResponseEntity.status(response.statusCode())
                    .headers(headers)
                    .body(output -> {
                        try (InputStream input = response.body()) {
                            input.transferTo(output);
                        }
                    });
        } catch (IOException error) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "实验工具代理不可达：" + error.getMessage());
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "实验工具代理被中断。");
        }
    }

    private static URI targetUri(WorkspaceRuntime runtime, HttpServletRequest request) {
        String path = request.getRequestURI();
        String query = request.getQueryString();
        String host = runtime.endpointHost();
        if (host.contains(":") && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        return URI.create("http://" + host + ":" + runtime.endpointPort()
                + path + (query == null || query.isBlank() ? "" : "?" + query));
    }

    private static void copyRequestHeaders(HttpRequest.Builder builder, HttpServletRequest request) {
        for (String name : Collections.list(request.getHeaderNames())) {
            if (REQUEST_HOP_HEADERS.contains(name.toLowerCase())) {
                continue;
            }
            List<String> values = Collections.list(request.getHeaders(name));
            if (!values.isEmpty()) {
                values.forEach(value -> builder.header(name, value));
            }
        }
    }

    private static HttpHeaders responseHeaders(HttpResponse<?> response) {
        HttpHeaders headers = new HttpHeaders();
        response.headers().map().forEach((name, values) -> {
            if (!RESPONSE_HOP_HEADERS.contains(name.toLowerCase())) {
                headers.put(name, values);
            }
        });
        return headers;
    }
}
