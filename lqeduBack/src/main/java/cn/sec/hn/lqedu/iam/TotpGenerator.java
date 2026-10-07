package cn.sec.hn.lqedu.iam;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;

/**
 * RFC 6238 TOTP 生成与校验（HMAC-SHA1、6 位、30 秒步长、±1 步窗口）。
 *
 * <p>参数选标准默认档，与 Google / Microsoft / 1Password 等主流认证器兼容；
 * 校验窗口 ±1 步（共 90 秒）用于容忍客户端时钟漂移——窗口再大就开始牺牲
 * 重放抗性，再小则对手机时间不准的用户过于苛刻。
 *
 * <p>自实现而非引依赖的理由同 {@link Base32Codec}。比较用
 * {@link MessageDigest#isEqual}：验证码本身不是长期密钥，但恒定时间比较
 * 不花任何代价，没有理由退化成 {@code equals}。
 */
public final class TotpGenerator {

    public static final String ALGORITHM = "SHA1";
    public static final int DIGITS = 6;
    public static final int PERIOD_SECONDS = 30;
    /** 允许的时钟漂移步数（前后各 1 步）。 */
    public static final int DEFAULT_WINDOW = 1;
    private static final int MODULO = 1_000_000;

    private TotpGenerator() {
    }

    /** 按给定时刻生成当前步的验证码（仅供测试与自校验使用，正常调用走 verify）。 */
    public static String generate(String secretBase32, Instant instant) {
        return generateAt(secretBase32, instant.getEpochSecond() / PERIOD_SECONDS);
    }

    /** 校验验证码是否命中「当前步 ± {@link #DEFAULT_WINDOW}」。 */
    public static boolean verify(String secretBase32, String code, Instant instant) {
        if (code == null || !code.matches("\\d{6}")) {
            return false;
        }
        long step = instant.getEpochSecond() / PERIOD_SECONDS;
        byte[] expected = code.getBytes(StandardCharsets.US_ASCII);
        for (int offset = -DEFAULT_WINDOW; offset <= DEFAULT_WINDOW; offset++) {
            String candidate = generateAt(secretBase32, step + offset);
            if (MessageDigest.isEqual(candidate.getBytes(StandardCharsets.US_ASCII), expected)) {
                return true;
            }
        }
        return false;
    }

    private static String generateAt(String secretBase32, long counter) {
        byte[] key = Base32Codec.decode(secretBase32);
        byte[] message = ByteBuffer.allocate(8).putLong(counter).array();
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(message);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            return String.format("%06d", binary % MODULO);
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("TOTP 计算失败：JDK 缺少 HmacSHA1 支持。", exception);
        }
    }
}