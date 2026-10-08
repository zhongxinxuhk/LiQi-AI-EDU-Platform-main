package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 头像魔数嗅探单测（P2）。
 *
 * <p>正例覆盖白名单四种格式；负例刻意包含「前缀相似但不同」的输入
 * （GIF88a / RIFX / RIFF+WAVE / 截断的 PNG），确保判据不是「包含某段字节」，
 * 而是「前缀逐字节相等」。
 */
class ImageSignatureTest {

    /* ══════════════════════ 正例 ══════════════════════ */

    @Test
    void sniffsJpegByThreeMagicBytes() {
        assertThat(ImageSignature.sniffContentType(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10))).isEqualTo(ImageSignature.JPEG);
        // 恰好只有魔数、无后续字节也应命中（判据是前缀，长度由上传侧单独约束）
        assertThat(ImageSignature.sniffContentType(bytes(0xFF, 0xD8, 0xFF))).isEqualTo(ImageSignature.JPEG);
    }

    @Test
    void sniffsPngByFullEightByteSignature() {
        assertThat(ImageSignature.sniffContentType(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))).isEqualTo(ImageSignature.PNG);
        assertThat(ImageSignature.sniffContentType(padded(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))).isEqualTo(ImageSignature.PNG);
    }

    @Test
    void sniffsBothGifVersions() {
        assertThat(ImageSignature.sniffContentType(text("GIF87a", 6))).isEqualTo(ImageSignature.GIF);
        assertThat(ImageSignature.sniffContentType(text("GIF89a", 6))).isEqualTo(ImageSignature.GIF);
    }

    @Test
    void sniffsWebpByRiffContainerAndWebpFourCC() {
        byte[] webp = new byte[16];
        System.arraycopy("RIFF".getBytes(), 0, webp, 0, 4);
        System.arraycopy("WEBP".getBytes(), 0, webp, 8, 4);
        assertThat(ImageSignature.sniffContentType(webp)).isEqualTo(ImageSignature.WEBP);
    }

    /* ══════════════════════ 反例 ══════════════════════ */

    @Test
    void rejectsTruncatedSignatures() {
        assertThat(ImageSignature.sniffContentType(bytes(0xFF, 0xD8))).isNull();
        assertThat(ImageSignature.sniffContentType(bytes(0x89, 0x50, 0x4E, 0x47))).isNull();
        assertThat(ImageSignature.sniffContentType(text("GIF8", 4))).isNull();
        // RIFF 命中但第 8..11 字节还不是完整 WEBP
        assertThat(ImageSignature.sniffContentType(text("RIFF", 11))).isNull();
    }

    @Test
    void rejectsLookalikeContainers() {
        // GIF 版本段不符
        assertThat(ImageSignature.sniffContentType(text("GIF88a", 6))).isNull();
        // RIFF 容器但不是 WebP（如 WAV）
        byte[] wav = new byte[16];
        System.arraycopy("RIFF".getBytes(), 0, wav, 0, 4);
        System.arraycopy("WAVE".getBytes(), 0, wav, 8, 4);
        assertThat(ImageSignature.sniffContentType(wav)).isNull();
        // RIFX 大端变体不在白名单
        assertThat(ImageSignature.sniffContentType(text("RIFX", 16))).isNull();
    }

    @Test
    void rejectsTextAndEmptyAndNull() {
        assertThat(ImageSignature.sniffContentType("hello avatar".getBytes())).isNull();
        assertThat(ImageSignature.sniffContentType(new byte[0])).isNull();
        assertThat(ImageSignature.sniffContentType(null)).isNull();
    }

    /* ══════════════════════ 工具 ══════════════════════ */

    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int index = 0; index < values.length; index++) {
            result[index] = (byte) values[index];
        }
        return result;
    }

    private static byte[] text(String prefix, int paddedLength) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(prefix.getBytes("US-ASCII"));
            while (out.size() < paddedLength) {
                out.write(0x00);
            }
            return out.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static byte[] padded(byte[] signature) {
        byte[] result = new byte[signature.length + 4];
        System.arraycopy(signature, 0, result, 0, signature.length);
        return result;
    }
}