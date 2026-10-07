package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TOTP 生成与校验单元测试（P1-20）。
 *
 * <p>期望值取 RFC 6238 Appendix B 的 SHA1 测试向量（8 位结果按本实现取模后
 * 保留低 6 位）。这是标准来源的交叉验证：若 HMAC、动态截断或模运算任一处写错，
 * 这些常量都不可能同时对上。
 */
class TotpGeneratorTest {

    /** RFC 6238 测试密钥 ASCII "12345678901234567890" 的 Base32 形式。 */
    private static final String RFC_SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    void matchesRfc6238Sha1VectorsTruncatedToSixDigits() {
        assertThat(TotpGenerator.generate(RFC_SECRET, Instant.ofEpochSecond(59L))).isEqualTo("287082");
        assertThat(TotpGenerator.generate(RFC_SECRET, Instant.ofEpochSecond(1111111109L))).isEqualTo("081804");
        assertThat(TotpGenerator.generate(RFC_SECRET, Instant.ofEpochSecond(1111111111L))).isEqualTo("050471");
        assertThat(TotpGenerator.generate(RFC_SECRET, Instant.ofEpochSecond(1234567890L))).isEqualTo("005924");
        assertThat(TotpGenerator.generate(RFC_SECRET, Instant.ofEpochSecond(2000000000L))).isEqualTo("279037");
        assertThat(TotpGenerator.generate(RFC_SECRET, Instant.ofEpochSecond(20000000000L))).isEqualTo("353130");
    }

    @Test
    void sameInstantProducesSameCode() {
        Instant moment = Instant.ofEpochSecond(1234567890L);
        assertThat(TotpGenerator.generate(RFC_SECRET, moment)).isEqualTo(TotpGenerator.generate(RFC_SECRET, moment));
    }

    @Test
    void acceptsOnlyAdjacentSteps() {
        Instant moment = Instant.ofEpochSecond(1111111109L);
        String code = TotpGenerator.generate(RFC_SECRET, moment);

        assertThat(TotpGenerator.verify(RFC_SECRET, code, moment)).isTrue();
        assertThat(TotpGenerator.verify(RFC_SECRET, code, moment.plusSeconds(30))).isTrue();
        assertThat(TotpGenerator.verify(RFC_SECRET, code, moment.minusSeconds(30))).isTrue();
        assertThat(TotpGenerator.verify(RFC_SECRET, code, moment.plusSeconds(90))).isFalse();
        assertThat(TotpGenerator.verify(RFC_SECRET, code, moment.minusSeconds(90))).isFalse();
    }

    @Test
    void rejectsMalformedCodes() {
        Instant now = Instant.ofEpochSecond(1234567890L);
        assertThat(TotpGenerator.verify(RFC_SECRET, null, now)).isFalse();
        assertThat(TotpGenerator.verify(RFC_SECRET, "", now)).isFalse();
        assertThat(TotpGenerator.verify(RFC_SECRET, "12345", now)).isFalse();
        assertThat(TotpGenerator.verify(RFC_SECRET, "1234567", now)).isFalse();
        assertThat(TotpGenerator.verify(RFC_SECRET, "abcdef", now)).isFalse();
        assertThat(TotpGenerator.verify(RFC_SECRET, "12 345", now)).isFalse();
    }
}