package cn.sec.hn.lqedu.iam;

import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.engines.SM4Engine;
import org.bouncycastle.crypto.modes.GCMBlockCipher;
import org.bouncycastle.crypto.params.AEADParameters;
import org.bouncycastle.crypto.params.KeyParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * IAM 自己的身份源密钥封装：SM4-GCM，密钥首次使用时生成并存入 iam_setting。
 * 控制台传入的明文只在 HTTPS/localhost 传输层出现，IAM 落库前重新加密。
 */
@Component
public class IamSecretCodec {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String KEY_SETTING = "iam.idp.secret.key";

    private final JdbcTemplate jdbc;
    private volatile byte[] key;

    public IamSecretCodec(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String encrypt(String plain) {
        if (plain == null || plain.isBlank()) {
            return null;
        }
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        GCMBlockCipher cipher = new GCMBlockCipher(new SM4Engine());
        cipher.init(true, new AEADParameters(new KeyParameter(key()), 128, iv));
        byte[] input = plain.getBytes(StandardCharsets.UTF_8);
        byte[] output = new byte[cipher.getOutputSize(input.length)];
        int len = cipher.processBytes(input, 0, input.length, output, 0);
        try {
            len += cipher.doFinal(output, len);
        } catch (Exception exception) {
            throw new IllegalStateException("SM4 加密失败", exception);
        }
        byte[] packed = new byte[iv.length + len];
        System.arraycopy(iv, 0, packed, 0, iv.length);
        System.arraycopy(output, 0, packed, iv.length, len);
        return Base64.getEncoder().encodeToString(packed);
    }

    public String decrypt(String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        byte[] packed = Base64.getDecoder().decode(base64);
        byte[] iv = Arrays.copyOfRange(packed, 0, 12);
        GCMBlockCipher cipher = new GCMBlockCipher(new SM4Engine());
        cipher.init(false, new AEADParameters(new KeyParameter(key()), 128, iv));
        byte[] output = new byte[cipher.getOutputSize(packed.length - 12)];
        int len = cipher.processBytes(packed, 12, packed.length - 12, output, 0);
        try {
            len += cipher.doFinal(output, len);
        } catch (Exception exception) {
            throw new IllegalStateException("SM4 解密失败", exception);
        }
        return new String(output, 0, len, StandardCharsets.UTF_8);
    }

    private byte[] key() {
        byte[] current = key;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (key != null) {
                return key;
            }
            String encoded = findKey();
            if (encoded == null) {
                byte[] raw = new byte[32];
                RANDOM.nextBytes(raw);
                encoded = Base64.getEncoder().encodeToString(raw);
                try {
                    jdbc.update("""
                            INSERT INTO iam_setting(setting_key, setting_value, updated_at)
                            VALUES (?, ?, NOW())
                            """, KEY_SETTING, encoded);
                } catch (DataIntegrityViolationException ignored) {
                    encoded = findKey();
                }
            }
            byte[] raw = Base64.getDecoder().decode(encoded);
            if (raw.length == 16) {
                key = raw;
            } else {
                SM3Digest digest = new SM3Digest();
                digest.update(raw, 0, raw.length);
                byte[] out = new byte[32];
                digest.doFinal(out, 0);
                key = Arrays.copyOf(out, 16);
            }
            return key;
        }
    }

    private String findKey() {
        List<String> rows = jdbc.queryForList(
                "SELECT setting_value FROM iam_setting WHERE setting_key = ?", String.class, KEY_SETTING);
        return rows.isEmpty() ? null : rows.get(0);
    }
}