package cn.sec.hn.lqedu.workspace;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.handler.AbstractHandlerMapping;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;
import org.springframework.web.socket.server.support.WebSocketHttpRequestHandler;

/**
 * 只接管带 Upgrade: websocket 的工作区请求；普通 HTTP 仍交给 MVC 代理。
 *
 * <p>显式把 WebSocket handler mapping 排在 RequestMappingHandlerMapping 之前，
 * 避免浏览器内核通道的握手被普通 GET 代理截获。
 */
@Configuration
public class WorkspaceWebSocketConfig {

    @Bean
    public HandlerMapping workspaceWebSocketMapping(WorkspaceService workspaceService) {
        WebSocketHttpRequestHandler handler = new WebSocketHttpRequestHandler(
                new JupyterWebSocketProxy(workspaceService),
                new DefaultHandshakeHandler()
        );

        AbstractHandlerMapping mapping = new AbstractHandlerMapping() {
            @Override
            protected Object getHandlerInternal(HttpServletRequest request) {
                if (!"websocket".equalsIgnoreCase(request.getHeader("Upgrade"))) {
                    return null;
                }
                String path = request.getRequestURI();
                if (!path.startsWith("/api/workspaces/") || !path.contains("/proxy/")) {
                    return null;
                }
                return handler;
            }
        };
        mapping.setOrder(-100);
        return mapping;
    }
}
