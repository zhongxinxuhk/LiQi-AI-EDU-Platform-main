package cn.sec.hn.lqedu.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 令牌签发 / 验证单元测试（P0-2 子束 1；子束 4 起为终态唯一身份通道）。
 *
 * <p>覆盖：载荷往返（actor 字段 + 双 TTL）、过期判定（固定时钟）、篡改拒绝
 * （重写载荷段但保留签名 → 必须先验签后解析）、换密钥拒绝、密钥强度启动校验
 * （终态下无条件必填）。
 */
class AuthTokenServiceTest {

    private static final String SECRET = "auth-token-service-test-secret-0123456789";
    private static final String OTHER_SECRET = "another-token-service-test-secret-9876543210";
    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final Instant NOW = Instant.parse("2026-10-09T00:00:00Z");

    private static AuthTokenService service(String secret, Instant now) {
        return new AuthTokenService(secret, 1800, 604800, new ObjectMapper(),
                Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void issuesPairWithActorClaimsAndIndependentTtls() {
        AuthTokenService service = service(SECRET, NOW);

        AuthTokenPair pair = service.issuePair(USER_ID, "student-01", List.of("student", "teacher"), "device-1");

        assertThat(pair.accessTokenExpiresIn()).isEqualTo(1800);
        assertThat(pair.refreshTokenExpiresIn()).isEqualTo(604800);

        AuthTokenClaims access = service.verify(pair.accessToken());
        assertThat(access.userId()).isEqualTo(USER_ID);
        assertThat(access.username()).isEqualTo("student-01");
        assertThat(access.roles()).containsExactly("student", "teacher");
        assertThat(access.deviceId()).isEqualTo("device-1");
        assertThat(access.type()).isEqualTo(AuthTokenType.access);
        assertThat(access.issuedAt()).isEqualTo(NOW);
        assertThat(access.expiresAt()).isEqualTo(NOW.plusSeconds(1800));

        AuthTokenClaims refresh = service.verify(pair.refreshToken());
        assertThat(refresh.type()).isEqualTo(AuthTokenType.refresh);
        assertThat(refresh.expiresAt()).isEqualTo(NOW.plusSeconds(604800));
    }

    @Test
    void expiredTokenReportsExpired() {
        String token = service(SECRET, NOW.minusSeconds(3600))
                .issuePair(USER_ID, "student-01", List.of("student"), null)
                .accessToken();

        assertThatThrownBy(() -> service(SECRET, NOW).verify(token))
                .isInstanceOf(AuthTokenException.class)
                .satisfies(exception -> assertThat(((AuthTokenException) exception).code()).isEqualTo("TOKEN_EXPIRED"));
    }

    @Test
    void tamperedPayloadIsRejectedBeforeParsing() {
        String token = service(SECRET, NOW)
                .issuePair(USER_ID, "student-01", List.of("student"), null)
                .accessToken();
        String[] parts = token.split("\\.");

        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"iss\":\"" + AuthTokenService.ISSUER + "\",\"sub\":\"" + USER_ID
                        + "\",\"roles\":[\"admin\"],\"typ\":\"access\",\"iat\":0,\"exp\":9999999999}")
                        .getBytes(StandardCharsets.UTF_8));
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThatThrownBy(() -> service(SECRET, NOW).verify(forged))
                .isInstanceOf(AuthTokenException.class)
                .satisfies(exception -> assertThat(((AuthTokenException) exception).code()).isEqualTo("TOKEN_INVALID"));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = service(OTHER_SECRET, NOW)
                .issuePair(USER_ID, "student-01", List.of("student"), null)
                .accessToken();

        assertThatThrownBy(() -> service(SECRET, NOW).verify(token))
                .isInstanceOf(AuthTokenException.class)
                .satisfies(exception -> assertThat(((AuthTokenException) exception).code()).isEqualTo("TOKEN_INVALID"));
    }

    @Test
    void requiresStrongSecretAtStartup() {
        assertThatThrownBy(() -> service("too-short", NOW).validateConfiguration())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LQEDU_AUTH_JWT_SECRET");

        assertThatThrownBy(() -> service("", NOW).validateConfiguration())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LQEDU_AUTH_JWT_SECRET");

        // .env.example 的占位值即使用户照抄（长度达标）也必须被拒绝
        assertThatThrownBy(() -> service("REPLACE_ME_WITH_STRONG_RANDOM_SECRET_AT_LEAST_32_CHARS", NOW)
                .validateConfiguration())
                .isInstanceOf(IllegalStateException.class);

        // 强密钥：通过
        service(SECRET, NOW).validateConfiguration();
    }
}
