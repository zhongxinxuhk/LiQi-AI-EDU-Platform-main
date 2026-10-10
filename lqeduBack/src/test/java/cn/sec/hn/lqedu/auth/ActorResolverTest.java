package cn.sec.hn.lqedu.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ActorResolver} 纯单测（P0-2 子束 2）：钉死三模式下的解析口径 ——
 * 令牌 actor 优先；legacy / dual 无令牌时退回旧头（与改造前逐字一致）；
 * bearer 下旧头连读都不读。
 *
 * <p>不启动 Spring：{@link ActorContext} 的写入口是包内可见的 ThreadLocal setter
 * （测试与被测类同包），直接模拟「过滤器验签成功」与「旧路径无令牌」两种状态。
 * 端到端行为（Controller 参数注入 + 审计落库参数）见
 * {@code ActorMigrationDualModeTest} / {@code ActorMigrationBearerModeTest}。
 */
class ActorResolverTest {

    private static final UUID TOKEN_USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID HEADER_USER_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @AfterEach
    void clearActorContext() {
        ActorContext.clear();
    }

    private static MockHttpServletRequest request(String userIdHeader, String roleHeader) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (userIdHeader != null) {
            request.addHeader("X-LQEDU-Actor-User-Id", userIdHeader);
        }
        if (roleHeader != null) {
            request.addHeader("X-LQEDU-Actor-Role", roleHeader);
        }
        return request;
    }

    private static void givenTokenActor(UUID userId, String... roles) {
        ActorContext.set(new ActorContext.Actor(userId, "probe", Arrays.asList(roles), "device-1", true));
    }

    // ---------- legacy：与改造前逐字一致的旧头语义 ----------

    @Test
    void legacyModeReadsLegacyHeadersExactlyAsBefore() {
        ActorResolver resolver = new ActorResolver("legacy");
        MockHttpServletRequest request = request(HEADER_USER_ID.toString(), "admin");

        assertThat(resolver.userId(request)).contains(HEADER_USER_ID);
        assertThat(resolver.role(request)).contains("admin");
        assertThat(resolver.hasRole(request, "admin")).isTrue();
        assertThat(resolver.hasRole(request, "ADMIN")).isTrue();
        assertThat(resolver.hasRole(request, "teacher")).isFalse();
    }

    @Test
    void legacyModeMalformedOrMissingUserIdYieldsNoActorInsteadOfError() {
        ActorResolver resolver = new ActorResolver("legacy");

        assertThat(resolver.userId(request("not-a-uuid", "admin"))).isEmpty();
        assertThat(resolver.userId(request("  ", "admin"))).isEmpty();
        assertThat(resolver.userId(request(null, null))).isEmpty();
        assertThat(resolver.userId(null)).isEmpty();
        assertThat(resolver.role(null)).isEmpty();
        assertThat(resolver.hasRole(null, "admin")).isFalse();
    }

    // ---------- dual：令牌优先；无令牌才退回旧头 ----------

    @Test
    void dualModeTokenActorAlwaysWinsOverForgedHeaders() {
        ActorResolver resolver = new ActorResolver("dual");
        givenTokenActor(TOKEN_USER_ID, "student", "teacher");
        MockHttpServletRequest request = request(HEADER_USER_ID.toString(), "admin");

        assertThat(resolver.userId(request)).contains(TOKEN_USER_ID);
        assertThat(resolver.role(request)).contains("student");
        assertThat(resolver.hasRole(request, "teacher")).isTrue();
        assertThat(resolver.hasRole(request, "admin")).isFalse();
    }

    @Test
    void dualModeWithoutTokenFallsBackToLegacyHeaders() {
        ActorResolver resolver = new ActorResolver("dual");
        MockHttpServletRequest request = request(HEADER_USER_ID.toString(), "teacher");

        assertThat(resolver.userId(request)).contains(HEADER_USER_ID);
        assertThat(resolver.role(request)).contains("teacher");
        assertThat(resolver.hasRole(request, "Teacher")).isTrue();
        assertThat(resolver.hasRole(request, "admin")).isFalse();
    }

    // ---------- bearer：旧头不是兼容，是伪造来源 ----------

    @Test
    void bearerModeNeverReadsLegacyHeaders() {
        ActorResolver resolver = new ActorResolver("bearer");
        MockHttpServletRequest request = request(HEADER_USER_ID.toString(), "admin");

        assertThat(resolver.userId(request)).isEmpty();
        assertThat(resolver.role(request)).isEmpty();
        assertThat(resolver.hasRole(request, "admin")).isFalse();
    }

    @Test
    void bearerModeUsesTokenActorWhenPresent() {
        ActorResolver resolver = new ActorResolver("bearer");
        givenTokenActor(TOKEN_USER_ID, "teacher");
        MockHttpServletRequest request = request(HEADER_USER_ID.toString(), "admin");

        assertThat(resolver.userId(request)).contains(TOKEN_USER_ID);
        assertThat(resolver.role(request)).contains("teacher");
        assertThat(resolver.hasRole(request, "TEACHER")).isTrue();
    }

    @Test
    void singleValueRoleSkipsBlankAndNullTokenRoles() {
        ActorResolver resolver = new ActorResolver("dual");
        givenTokenActor(TOKEN_USER_ID, null, " ", "teacher");

        assertThat(resolver.role(request(null, "admin"))).contains("teacher");
    }

    @Test
    void tokenWithoutAnyUsableRoleYieldsEmptySingleValueRole() {
        ActorResolver resolver = new ActorResolver("dual");
        givenTokenActor(TOKEN_USER_ID, null, " ");

        assertThat(resolver.role(request(null, "admin"))).isEmpty();
        assertThat(resolver.hasRole(request(null, "admin"), "admin")).isFalse();
    }
}
