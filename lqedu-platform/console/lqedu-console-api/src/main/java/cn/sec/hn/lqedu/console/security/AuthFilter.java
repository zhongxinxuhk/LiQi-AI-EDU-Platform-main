package cn.sec.hn.lqedu.console.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 底座 API 的统一守卫：除登录端点、健康检查与静态资源外，均要求有效会话令牌。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AuthFilter extends OncePerRequestFilter {

    private final AuthService auth;
    private final String internalToken;

    public AuthFilter(AuthService auth,
                      @Value("${lqedu.console.internal-token:}") String internalToken) {
        this.auth = auth;
        this.internalToken = internalToken;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())
                || !path.startsWith("/api/")
                || path.startsWith("/api/v1/auth/")
                || path.equals("/api/v1/ping")) {
            chain.doFilter(request, response);
            return;
        }

        if (path.startsWith("/api/internal/")) {
            if (!validInternalToken(request.getHeader("X-LQEdu-Internal-Token"))) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"message\":\"内部调用凭据无效\"}");
                return;
            }
            chain.doFilter(request, response);
            return;
        }

        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
        if (token == null || !auth.isValid(token)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"message\":\"未登录或登录已过期\"}");
            return;
        }
        request.setAttribute("lqedu.actor", auth.subject(token));
        request.setAttribute("lqedu.roles", auth.roles(token));
        chain.doFilter(request, response);
    }

    private boolean validInternalToken(String provided) {
        if (internalToken == null || internalToken.isBlank() || provided == null) {
            return false;
        }
        return MessageDigest.isEqual(
                internalToken.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }
}
