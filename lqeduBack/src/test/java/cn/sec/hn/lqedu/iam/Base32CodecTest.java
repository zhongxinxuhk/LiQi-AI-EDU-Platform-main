package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Base32 编解码单元测试（P1-20）。
 *
 * <p>期望值取 RFC 4648 §10 官方测试向量（foobar 系列）+ TOTP 场景里最常见的
 * 「12345678901234567890」密钥；两条互相独立的标准来源，避免自证。
 */
class Base32CodecTest {

    @Test
    void encodesRfc4648Vectors() {
        assertThat(Base32Codec.encode("".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(Base32Codec.encode("f".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MY");
        assertThat(Base32Codec.encode("fo".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXQ");
        assertThat(Base32Codec.encode("foo".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6");
        assertThat(Base32Codec.encode("foob".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YQ");
        assertThat(Base32Codec.encode("fooba".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTB");
        assertThat(Base32Codec.encode("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
        assertThat(Base32Codec.encode("12345678901234567890".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
    }

    @Test
    void decodeAcceptsPaddingCaseAndWhitespace() {
        assertThat(new String(Base32Codec.decode("MZXW6YTBOI======"), StandardCharsets.US_ASCII)).isEqualTo("foobar");
        assertThat(new String(Base32Codec.decode("mzxw6ytboi"), StandardCharsets.US_ASCII)).isEqualTo("foobar");
        assertThat(new String(Base32Codec.decode("MZXW 6YTB\nOI"), StandardCharsets.US_ASCII)).isEqualTo("foobar");
    }

    @Test
    void decodeRejectsIllegalCharactersAndTruncatedText() {
        assertThatThrownBy(() -> Base32Codec.decode("MZXW6!"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("非法字符");
        // “AB” 只有 2 个零散位且其中 1 位非零：说明文本被截断，而不是合法短文本
        assertThatThrownBy(() -> Base32Codec.decode("AB"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("填充位");
        assertThatThrownBy(() -> Base32Codec.decode(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void roundTripsRandomBytes() {
        SecureRandom random = new SecureRandom();
        for (int length = 0; length < 50; length++) {
            byte[] data = new byte[length];
            random.nextBytes(data);
            assertThat(Base32Codec.decode(Base32Codec.encode(data))).isEqualTo(data);
        }
    }
}