package cn.sec.hn.lqedu.workspace;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.SubProtocolCapable;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jupyter 内核 WebSocket 透传。
 *
 * <p>浏览器与容器之间只做双向消息转发，不解析 Jupyter 协议。
 */
public class JupyterWebSocketProxy extends AbstractWebSocketHandler implements SubProtocolCapable {

    private static final Logger log = LoggerFactory.getLogger(JupyterWebSocketProxy.class);
    private static final String UPSTREAM = "lqedu.workspace.upstream";
    private static final String JUPYTER_SUBPROTOCOL = "v1.kernel.websocket.jupyter.org";
    private static final Pattern PATH = Pattern.compile(
            "^/api/workspaces/([^/]+)/proxy/([^/]+)(/.*)?$"
    );

    private final WorkspaceService workspaceService;
    private final StandardWebSocketClient client = new StandardWebSocketClient();

    public JupyterWebSocketProxy(WorkspaceService workspaceService) {
        this.workspaceService = workspaceService;
    }

    @Override
    public List<String> getSubProtocols() {
        return List.of(JUPYTER_SUBPROTOCOL);
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession downstream) {
        URI uri = downstream.getUri();
        if (uri == null) {
            closeQuietly(downstream, CloseStatus.BAD_DATA);
            return;
        }
        Matcher matcher = PATH.matcher(uri.getRawPath());
        if (!matcher.matches() || !"jupyter".equals(matcher.group(2))) {
            closeQuietly(downstream, CloseStatus.POLICY_VIOLATION);
            return;
        }

        try {
            UUID sessionId = UUID.fromString(matcher.group(1));
            WorkspaceRuntime runtime = workspaceService.requireRuntime(sessionId);
            String host = runtime.endpointHost();
            if (host.contains(":") && !host.startsWith("[")) {
                host = "[" + host + "]";
            }
            String query = uri.getRawQuery();
            URI target = URI.create("ws://" + host + ":" + runtime.endpointPort()
                    + uri.getRawPath() + (query == null ? "" : "?" + query));

            WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
            headers.add("Sec-WebSocket-Protocol", JUPYTER_SUBPROTOCOL);
            copyHeader(downstream, headers, "Cookie");
            copyHeader(downstream, headers, "Authorization");

            WebSocketSession upstream = client.execute(
                    new RelayHandler(downstream),
                    headers,
                    target
            ).get(5, TimeUnit.SECONDS);
            downstream.getAttributes().put(UPSTREAM, upstream);
        } catch (Exception error) {
            log.warn("工作区 WebSocket 连接失败，session={}：{}", matcher.group(1), message(error));
            closeQuietly(downstream, CloseStatus.SERVER_ERROR);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession downstream, TextMessage message) throws Exception {
        WebSocketSession upstream = upstream(downstream);
        if (upstream != null && upstream.isOpen()) {
            synchronized (upstream) {
                upstream.sendMessage(message);
            }
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession downstream, BinaryMessage message) throws Exception {
        WebSocketSession upstream = upstream(downstream);
        if (upstream != null && upstream.isOpen()) {
            synchronized (upstream) {
                upstream.sendMessage(new BinaryMessage(message.getPayload().duplicate()));
            }
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession downstream, CloseStatus status) {
        closeQuietly(upstream(downstream), status);
    }

    @Override
    public void handleTransportError(WebSocketSession downstream, Throwable exception) {
        log.debug("工作区 WebSocket 传输异常：{}", message(exception));
        closeQuietly(upstream(downstream), CloseStatus.SERVER_ERROR);
        closeQuietly(downstream, CloseStatus.SERVER_ERROR);
    }

    private static WebSocketSession upstream(WebSocketSession downstream) {
        Object value = downstream.getAttributes().get(UPSTREAM);
        return value instanceof WebSocketSession session ? session : null;
    }

    private static void copyHeader(WebSocketSession source, WebSocketHttpHeaders target, String name) {
        List<String> values = source.getHandshakeHeaders().get(name);
        if (values != null) {
            values.forEach(value -> target.add(name, value));
        }
    }

    private static void closeQuietly(WebSocketSession session, CloseStatus status) {
        if (session == null) {
            return;
        }
        try {
            if (session.isOpen()) {
                session.close(status);
            }
        } catch (IOException ignored) {
            // 连接已经断开时无需再抛错
        }
    }

    private static String message(Throwable error) {
        return error.getMessage() == null || error.getMessage().isBlank()
                ? error.getClass().getSimpleName()
                : error.getMessage();
    }

    private final class RelayHandler extends AbstractWebSocketHandler {
        private final WebSocketSession downstream;

        private RelayHandler(WebSocketSession downstream) {
            this.downstream = downstream;
        }

        @Override
        protected void handleTextMessage(WebSocketSession upstream, TextMessage message) throws Exception {
            synchronized (downstream) {
                if (downstream.isOpen()) {
                    downstream.sendMessage(message);
                }
            }
        }

        @Override
        protected void handleBinaryMessage(WebSocketSession upstream, BinaryMessage message) throws Exception {
            synchronized (downstream) {
                if (downstream.isOpen()) {
                    downstream.sendMessage(new BinaryMessage(message.getPayload().duplicate()));
                }
            }
        }

        @Override
        public void afterConnectionClosed(WebSocketSession upstream, CloseStatus status) {
            closeQuietly(downstream, status);
        }

        @Override
        public void handleTransportError(WebSocketSession upstream, Throwable exception) {
            closeQuietly(downstream, CloseStatus.SERVER_ERROR);
        }
    }
}
