package cn.sec.hn.lqedu.auth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 身份模式退场（P0-2 子束 4）：终态只接受 {@code bearer}；
 * legacy / dual 与未知值一律启动失败（回退 = 回滚发布版本）。
 */
class AuthModeTest {

    @Test
    void blankOrDefaultValueMeansBearer() {
        assertThat(AuthMode.from(null)).isEqualTo(AuthMode.bearer);
        assertThat(AuthMode.from("")).isEqualTo(AuthMode.bearer);
        assertThat(AuthMode.from("  ")).isEqualTo(AuthMode.bearer);
        assertThat(AuthMode.from("bearer")).isEqualTo(AuthMode.bearer);
        assertThat(AuthMode.from(" BEARER ")).isEqualTo(AuthMode.bearer);
    }

    @Test
    void retiredModesFailFastWithRollbackHint() {
        assertThatThrownBy(() -> AuthMode.from("legacy"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("退场")
                .hasMessageContaining("回滚发布版本");
        assertThatThrownBy(() -> AuthMode.from("dual"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("退场");
    }

    @Test
    void unknownValuesAreRejected() {
        assertThatThrownBy(() -> AuthMode.from("triple"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("lqedu.auth.mode");
    }
}
