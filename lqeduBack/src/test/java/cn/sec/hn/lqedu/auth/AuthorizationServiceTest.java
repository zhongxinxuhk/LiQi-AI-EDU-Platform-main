package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 方法级授权判定单元（P0-2 子束 3；子束 4 起无条件启用）。
 *
 * <p>不依赖 Spring 与 HTTP，锁死 {@link AuthorizationService} 的每一条判定语义；
 * 无 actor 一律 fail-closed（不再存在任何模式开关 / 旧头 / 入参回退分支）。
 */
class AuthorizationServiceTest {

    private static final UUID ACTOR_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final UUID OTHER_ID = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");

    private final AuthorizationService service = new AuthorizationService();

    @Test
    void adminIsAlwaysASuperset() {
        assertThat(service.hasAnyRole(List.of("admin"), "teacher")).isTrue();
        assertThat(service.hasAnyRole(List.of("Admin"), "teacher")).isTrue();
        assertThat(service.isAdmin(List.of("ADMIN"))).isTrue();
    }

    @Test
    void roleMatchIsCaseInsensitiveAndAnyOf() {
        assertThat(service.hasAnyRole(List.of("Teacher"), "student", "teacher")).isTrue();
        assertThat(service.hasAnyRole(List.of("student", "teacher"), "teacher")).isTrue();
        assertThat(service.hasAnyRole(List.of("student"), "teacher", "admin")).isFalse();
        assertThat(service.hasAnyRole(List.of(), "student")).isFalse();
        assertThat(service.hasAnyRole(Collections.singletonList(null), "student")).isFalse();
    }

    @Test
    void requireAnyRoleThrows403OnMissAndPassesOnHit() {
        assertThatCode(() -> service.requireAnyRole(List.of("teacher"), new String[]{"teacher"}))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> service.requireAnyRole(List.of("student"), new String[]{"teacher"}))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).status())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void selfOrAdminAllowsSelfAndAdmin() {
        assertThatCode(() -> service.requireSelfOrAdmin(ACTOR_ID, List.of("student"), ACTOR_ID))
                .doesNotThrowAnyException();
        assertThatCode(() -> service.requireSelfOrAdmin(ACTOR_ID, List.of("admin"), OTHER_ID))
                .doesNotThrowAnyException();
    }

    @Test
    void selfOrAdminRejectsCrossUserAndUnparsableIdentity() {
        assertThatThrownBy(() -> service.requireSelfOrAdmin(ACTOR_ID, List.of("student"), OTHER_ID))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.requireSelfOrAdmin(ACTOR_ID, List.of("student"), null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void bindActorIdentityUsesActorWhenItMatchesOrIsAbsent() {
        assertThat(service.bindActorIdentity(ACTOR_ID, null)).isEqualTo(ACTOR_ID);
        assertThat(service.bindActorIdentity(ACTOR_ID, ACTOR_ID)).isEqualTo(ACTOR_ID);
    }

    @Test
    void bindActorIdentityRejectsMismatchAndMissingActor() {
        assertThatThrownBy(() -> service.bindActorIdentity(ACTOR_ID, OTHER_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).status())
                        .isEqualTo(HttpStatus.FORBIDDEN));
        // 过渡回退已随子束 4 删除：actor 缺失（未经令牌到达）一律 fail-closed
        assertThatThrownBy(() -> service.bindActorIdentity(null, OTHER_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).status())
                        .isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> service.bindActorIdentity(null, null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void nonAdminIsForcedToOwnAuditIdentity() {
        assertThat(service.restrictActorFilter(ACTOR_ID, false, null)).isEqualTo(ACTOR_ID);
        assertThat(service.restrictActorFilter(ACTOR_ID, false, ACTOR_ID)).isEqualTo(ACTOR_ID);
    }

    @Test
    void nonAdminCannotProbeOthersAuditIdentities() {
        assertThatThrownBy(() -> service.restrictActorFilter(ACTOR_ID, false, OTHER_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).status())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void adminPassesRequestedAuditIdentityThrough() {
        assertThat(service.restrictActorFilter(ACTOR_ID, true, OTHER_ID)).isEqualTo(OTHER_ID);
    }

    @Test
    void auditFilterWithoutActorIsFailClosed() {
        assertThatThrownBy(() -> service.restrictActorFilter(null, false, OTHER_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> assertThat(((ApiException) exception).status())
                        .isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> service.restrictActorFilter(null, true, OTHER_ID))
                .isInstanceOf(ApiException.class);
    }
}
