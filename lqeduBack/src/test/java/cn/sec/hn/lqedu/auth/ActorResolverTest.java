package cn.sec.hn.lqedu.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ActorResolver} 纯单测（P0-2 子束 2；子束 4 起只认令牌）。
 *
 * <p>锁定终态口径：actor 只来自 {@link ActorContext}（过滤器验签令牌后写入）；
 * 旧身份头字面量已随子束 4 从主源码删除 —— 即使伪造也零效果（连读都不读）。
 *
 * <p>不启动 Spring：{@link ActorContext} 的写入口是包内可见的 ThreadLocal setter
 * （测试与被测类同包），直接模拟「过滤器验签成功」与「未认证」两种状态。
 */
class ActorResolverTest {

    private static final UUID TOKEN_USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID HEADER_USER_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    private final ActorResolver resolver = new ActorResolver();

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

    @Test
    void tokenActorIsTheOnlySourceEvenWhenForgedHeadersPresent() {
        givenTokenActor(TOKEN_USER_ID, "student", "teacher");
        MockHttpServletRequest request = request(HEADER_USER_ID.toString(), "admin");

        assertThat(resolver.userId(request)).contains(TOKEN_USER_ID);
        assertThat(resolver.role(request)).contains("student");
        assertThat(resolver.hasRole(request, "teacher")).isTrue();
        assertThat(resolver.hasRole(request, "admin")).isFalse();
    }

    @Test
    void forgedLegacyHeadersAreIgnoredEntirely() {
        MockHttpServletRequest request = request(HEADER_USER_ID.toString(), "admin");

        assertThat(resolver.userId(request)).isEmpty();
        assertThat(resolver.role(request)).isEmpty();
        assertThat(resolver.hasRole(request, "admin")).isFalse();
    }

    @Test
    void unauthenticatedRequestsYieldNoActor() {
        assertThat(resolver.userId(request(null, null))).isEmpty();
        assertThat(resolver.role(request(null, null))).isEmpty();
        assertThat(resolver.userId(null)).isEmpty();
        assertThat(resolver.role(null)).isEmpty();
        assertThat(resolver.hasRole(null, "admin")).isFalse();
    }

    @Test
    void singleValueRoleSkipsBlankAndNullTokenRoles() {
        givenTokenActor(TOKEN_USER_ID, null, " ", "teacher");

        assertThat(resolver.role(request(null, "admin"))).contains("teacher");
    }

    @Test
    void tokenWithoutAnyUsableRoleYieldsEmptySingleValueRole() {
        givenTokenActor(TOKEN_USER_ID, null, " ");

        assertThat(resolver.role(request(null, null))).isEmpty();
        assertThat(resolver.hasRole(request(null, null), "admin")).isFalse();
    }

    @Test
    void roleMatchIsCaseInsensitive() {
        givenTokenActor(TOKEN_USER_ID, "Teacher");

        assertThat(resolver.hasRole(request(null, null), "teacher")).isTrue();
        assertThat(resolver.hasRole(request(null, null), "TEACHER")).isTrue();
        assertThat(resolver.hasRole(request(null, null), "student")).isFalse();
    }
}
