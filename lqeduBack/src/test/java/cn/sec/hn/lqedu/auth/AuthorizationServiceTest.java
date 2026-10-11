package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 方法级授权判定单元（P0-2 子束 3）：不依赖 Spring 与 HTTP，锁死
 * {@link AuthorizationService} 的每一条判定语义（实现依据：立项报告 §五·补 §2 / §6）。
 */
class AuthorizationServiceTest {

    private static final UUID ACTOR_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final UUID OTHER_ID = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");

    private static final AuthorizationService LEGACY = new AuthorizationService("legacy");
    private static final AuthorizationService DUAL = new AuthorizationService("dual");
    private static final AuthorizationService BEARER = new AuthorizationService("bearer");

    @Nested
    class 模式开关 {

        @Test
        void legacyIsAsleep() {
            assertThat(LEGACY.enforcementEnabled()).isFalse();
            assertThat(LEGACY.tokenActorRequired()).isFalse();
        }

        @Test
        void dualEnforcesButStillToleratesBasicOnlyRequests() {
            assertThat(DUAL.enforcementEnabled()).isTrue();
            assertThat(DUAL.tokenActorRequired()).isFalse();
        }

        @Test
        void bearerRequiresTokenActor() {
            assertThat(BEARER.enforcementEnabled()).isTrue();
            assertThat(BEARER.tokenActorRequired()).isTrue();
        }
    }

    @Nested
    class 角色判定 {

        @Test
        void adminIsAlwaysASuperset() {
            assertThat(DUAL.hasAnyRole(List.of("admin"), "teacher")).isTrue();
            assertThat(DUAL.hasAnyRole(List.of("Admin"), "teacher")).isTrue();
            assertThat(DUAL.isAdmin(List.of("ADMIN"))).isTrue();
        }

        @Test
        void roleMatchIsCaseInsensitiveAndAnyOf() {
            assertThat(DUAL.hasAnyRole(List.of("Teacher"), "student", "teacher")).isTrue();
            assertThat(DUAL.hasAnyRole(List.of("student", "teacher"), "teacher")).isTrue();
            assertThat(DUAL.hasAnyRole(List.of("student"), "teacher", "admin")).isFalse();
            assertThat(DUAL.hasAnyRole(List.of(), "student")).isFalse();
            assertThat(DUAL.hasAnyRole(java.util.Collections.singletonList(null), "student")).isFalse();
        }

        @Test
        void requireAnyRoleThrows403OnMissAndPassesOnHit() {
            assertThatCode(() -> DUAL.requireAnyRole(List.of("teacher"), new String[]{"teacher"}))
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> DUAL.requireAnyRole(List.of("student"), new String[]{"teacher"}))
                    .isInstanceOf(ApiException.class)
                    .satisfies(exception -> assertThat(((ApiException) exception).status())
                            .isEqualTo(HttpStatus.FORBIDDEN));
        }
    }

    @Nested
    class 归属判定 {

        @Test
        void selfOrAdminAllowsSelfAndAdmin() {
            assertThatCode(() -> DUAL.requireSelfOrAdmin(ACTOR_ID, List.of("student"), ACTOR_ID))
                    .doesNotThrowAnyException();
            assertThatCode(() -> DUAL.requireSelfOrAdmin(ACTOR_ID, List.of("admin"), OTHER_ID))
                    .doesNotThrowAnyException();
        }

        @Test
        void selfOrAdminRejectsCrossUserAndUnparsableIdentity() {
            assertThatThrownBy(() -> DUAL.requireSelfOrAdmin(ACTOR_ID, List.of("student"), OTHER_ID))
                    .isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> DUAL.requireSelfOrAdmin(ACTOR_ID, List.of("student"), null))
                    .isInstanceOf(ApiException.class);
        }
    }

    @Nested
    class 入参身份绑定 {

        @Test
        void actorWinsWhenActorPresent() {
            assertThat(DUAL.bindActorIdentity(ACTOR_ID, null)).isEqualTo(ACTOR_ID);
            assertThat(DUAL.bindActorIdentity(ACTOR_ID, ACTOR_ID)).isEqualTo(ACTOR_ID);
        }

        @Test
        void mismatchedRequestedIdentityIsRejected() {
            assertThatThrownBy(() -> DUAL.bindActorIdentity(ACTOR_ID, OTHER_ID))
                    .isInstanceOf(ApiException.class)
                    .satisfies(exception -> assertThat(((ApiException) exception).status())
                            .isEqualTo(HttpStatus.FORBIDDEN));
            assertThatThrownBy(() -> BEARER.bindActorIdentity(ACTOR_ID, OTHER_ID))
                    .isInstanceOf(ApiException.class);
        }

        @Test
        void missingActorFallsBackToRequestedIdentity() {
            assertThat(DUAL.bindActorIdentity(null, OTHER_ID)).isEqualTo(OTHER_ID);
            assertThat(BEARER.bindActorIdentity(null, OTHER_ID)).isEqualTo(OTHER_ID);
        }

        @Test
        void legacyPassesRequestedIdentityThroughEvenWhenMismatched() {
            assertThat(LEGACY.bindActorIdentity(ACTOR_ID, OTHER_ID)).isEqualTo(OTHER_ID);
            assertThat(LEGACY.bindActorIdentity(null, null)).isNull();
        }
    }

    @Nested
    class 审计自助过滤 {

        @Test
        void nonAdminIsForcedToOwnIdentity() {
            assertThat(DUAL.restrictActorFilter(ACTOR_ID, false, null)).isEqualTo(ACTOR_ID);
            assertThat(DUAL.restrictActorFilter(ACTOR_ID, false, ACTOR_ID)).isEqualTo(ACTOR_ID);
        }

        @Test
        void nonAdminCannotProbeOthersIdentities() {
            assertThatThrownBy(() -> DUAL.restrictActorFilter(ACTOR_ID, false, OTHER_ID))
                    .isInstanceOf(ApiException.class)
                    .satisfies(exception -> assertThat(((ApiException) exception).status())
                            .isEqualTo(HttpStatus.FORBIDDEN));
        }

        @Test
        void adminAndAbsentActorPassThrough() {
            assertThat(DUAL.restrictActorFilter(ACTOR_ID, true, OTHER_ID)).isEqualTo(OTHER_ID);
            assertThat(DUAL.restrictActorFilter(null, false, OTHER_ID)).isEqualTo(OTHER_ID);
        }

        @Test
        void legacyIsAsleep() {
            assertThat(LEGACY.restrictActorFilter(ACTOR_ID, false, OTHER_ID)).isEqualTo(OTHER_ID);
        }
    }
}
