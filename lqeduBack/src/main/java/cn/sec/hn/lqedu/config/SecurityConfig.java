package cn.sec.hn.lqedu.config;

import cn.sec.hn.lqedu.auth.ActorContext;
import cn.sec.hn.lqedu.auth.AuthMode;
import cn.sec.hn.lqedu.auth.AuthTokenFilter;
import cn.sec.hn.lqedu.auth.AuthTokenService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {

    /**
     * 安全链（P0-2 终态，子束 4「退场与固化」后固定为 bearer）。
     *
     * <p>Basic 保留但唯一可达面收窄到 {@code /api/admin/auth/**}（登录前系统端点，
     * 见立项报告 §五·补 决策 3）；其余路径只认用户令牌 principal，服务账号在业务面一律
     * 403（旧头 / Basic 业务路径代码已随子束 4 删除）；未认证请求由 JSON 401 入口点接管。
     * {@code lqedu.auth.mode} 仍读取并强校验 —— legacy / dual / 未知值启动失败。
     */
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CorsConfigurationSource corsConfigurationSource,
            AuthTokenService authTokenService,
            ObjectMapper objectMapper,
            @Value("${lqedu.auth.mode:bearer}") String rawAuthMode
    ) throws Exception {
        // 终态只支持 bearer：legacy / dual / 未知值在此启动失败（回退 = 回滚发布版本，见立项报告 §六）。
        // 校验结果不再参与分支 —— 旧路径代码已随子束 4 删除。
        AuthMode.from(rawAuthMode);
        AuthenticationEntryPoint jsonUnauthorizedEntryPoint = (request, response, authException) -> {
            response.setContentType("application/json;charset=UTF-8");
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write("{\"message\":\"未授权访问。\"}");
        };
        // bearer 下的业务面判据：principal 必须是 AuthTokenFilter 验签后注入的 actor。
        // 匿名主体（principal 为字符串）与服务账号（UserDetails）都不满足 —— 后者仅剩
        // /api/admin/auth/** 这一条显式规则可达（见下方授权分支）。
        AuthorizationManager<RequestAuthorizationContext> tokenPrincipalOnly = (authentication, context) ->
                new AuthorizationDecision(authentication.get() != null
                        && authentication.get().getPrincipal() instanceof ActorContext.Actor);

        http.cors(cors -> cors.configurationSource(corsConfigurationSource))
                // CSRF = disable 是**有据可依的取舍**，不是漏配：
                // ① 本 API 无 Cookie 会话（见下方 SessionCreationPolicy.STATELESS），凭据只走 Authorization 头；
                // ② 跨站请求无法自定义 Authorization 头（会先触发预检），而 CORS 允许头是白名单枚举，非白名单来源过不了预检；
                // 因此经典 CSRF 无攻击面。若未来引入 Cookie 会话，必须同时开启 CSRF 并给状态变更端点发令牌。
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        // JSON API 的最小权限 CSP：不加载任何资源、禁止被嵌套。
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .frameOptions(frame -> frame.deny())
                        // HSTS 对全部请求写出：浏览器只在 HTTPS 响应上采纳该头，HTTP 响应多写无副作用；
                        // 而线上 TLS 由入口网关终结，默认的 secure-only 匹配器看不到 isSecure()=true，会静默不出头。
                        .httpStrictTransportSecurity(hsts -> hsts
                                .maxAgeInSeconds(31536000)
                                .includeSubDomains(true)
                                .requestMatcher(AnyRequestMatcher.INSTANCE)))
                .authorizeHttpRequests(authorize -> {
                    authorize.requestMatchers("/", "/error").permitAll()
                            .requestMatchers("/api/system/middleware/health").permitAll()
                            .requestMatchers("/api/auth/**").permitAll()
                            // 登录前系统端点：服务账号（Basic）唯一可达面（R1；子束 3 决策）。
                            .requestMatchers("/api/admin/auth/**").authenticated()
                            // 其余一切只认用户令牌 principal（服务账号在业务面一律拒绝）。
                            .requestMatchers("/api/workspaces/**").access(tokenPrincipalOnly)
                            .requestMatchers("/api/admin/**").access(tokenPrincipalOnly);
                    authorize.anyRequest().access(tokenPrincipalOnly);
                });
        // 服务账号仍需装配（唯一可达面已收窄到 /api/admin/auth/**，见上方授权分支）。
        http.httpBasic(httpBasic -> httpBasic.authenticationEntryPoint(jsonUnauthorizedEntryPoint))
                .exceptionHandling(handling -> handling.authenticationEntryPoint(jsonUnauthorizedEntryPoint));
        http.addFilterBefore(new AuthTokenFilter(authTokenService, objectMapper),
                UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${lqedu.cors.allowed-origins}") List<String> allowedOrigins
    ) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "Origin", "X-Requested-With"));
        configuration.setExposedHeaders(List.of("Location"));
        // 浏览器不直连后端（一律经 BFF），无任何合法的「带凭据跨源请求」场景；
        // 关闭后即使来源在白名单内也不回 Access-Control-Allow-Credentials。
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    ObjectMapper objectMapper() {
        return new ObjectMapper();
    }

    @Bean
    UserDetailsService backendUserDetailsService(
            @Value("${spring.security.user.name}") String username,
            @Value("${spring.security.user.password}") String password,
            PasswordEncoder passwordEncoder
    ) {
        return new InMemoryUserDetailsManager(User.withUsername(username)
                .password(passwordEncoder.encode(password))
                .roles("BACKEND_ADMIN")
                .build());
    }
}

