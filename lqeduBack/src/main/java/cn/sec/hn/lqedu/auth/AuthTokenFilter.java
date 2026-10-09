package cn.sec.hn.lqedu.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 用户令牌过滤器（P0-2 子束 1）。
 *
 * <p>语义（由 {@code lqedu.auth.mode} 决定）：
 * <ul>
 *   <li>{@code legacy}：休眠（直接放行，零行为变化）；</li>
 *   <li>{@code dual} / {@code bearer}：请求带 {@code Authorization: Bearer <token>} 时验签，
 *       成功则把 actor 同时注入 {@link SecurityContextHolder} 与 {@link ActorContext}
 *       （角色映射为 {@code ROLE_*} 权限）；</li>
 *   <li>验签失败一律 401（机器码 {@code TOKEN_EXPIRED} / {@code TOKEN_INVALID}），
 *       <b>不静默回退旧路径</b> —— 否则令牌问题会被 Basic 兜底掩盖，灰度期永远观测不到；</li>
 *   <li>不带 Bearer 的请求原样放行：dual 仍可走 Basic（过渡），bearer 下 Basic 已关闭、
 *       由安全链按授权规则拒绝。</li>
 * </ul>
 *
 * <p>refresh 令牌不能当访问令牌用（typ != access → 401）。旧身份头
 * {@code X-LQEDU-Actor-*} 在 dual / bearer 下被过滤器无视：actor 只从令牌取。
 */
public class AuthTokenFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final AuthMode mode;
    private final AuthTokenService tokenService;
    private final ObjectMapper objectMapper;

    public AuthTokenFilter(String mode, AuthTokenService tokenService, ObjectMapper objectMapper) {
        this.mode = AuthMode.from(mode);
        this.tokenService = tokenService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (mode == AuthMode.legacy) {
            filterChain.doFilter(request, response);
            return;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            filterChain.doFilter(request, response);
            return;
        }
        AuthTokenClaims claims;
        try {
            claims = tokenService.verify(header.substring(BEARER_PREFIX.length()).trim());
            if (claims.type() != AuthTokenType.access) {
                throw new AuthTokenException(AuthTokenException.Reason.INVALID, "刷新令牌不能用于业务请求。");
            }
        } catch (AuthTokenException exception) {
            writeUnauthorized(response, exception);
            return;
        }

        ActorContext.Actor actor = new ActorContext.Actor(claims.userId(), claims.username(), claims.roles(),
                claims.deviceId(), true);
        List<SimpleGrantedAuthority> authorities = claims.roles().stream()
                .filter(role -> role != null && !role.isBlank())
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.trim().toUpperCase(Locale.ROOT)))
                .toList();
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(actor, null, authorities);
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        ActorContext.set(actor);
        try {
            filterChain.doFilter(request, response);
        } finally {
            ActorContext.clear();
        }
    }

    private void writeUnauthorized(HttpServletResponse response, AuthTokenException exception) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(
                Map.of("message", exception.getMessage(), "code", exception.code())));
    }
}
