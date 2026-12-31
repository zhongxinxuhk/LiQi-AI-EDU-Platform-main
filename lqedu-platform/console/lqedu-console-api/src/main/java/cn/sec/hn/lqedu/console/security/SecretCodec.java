package cn.sec.hn.lqedu.console.security;

import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.engines.SM4Engine;
import org.bouncycastle.crypto.modes.GCMBlockCipher;
import org.bouncycastle.crypto.params.AEADParameters;
import org.bouncycastle.crypto.params.KeyParameter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 连接凭据的国密封装：SM4-GCM，支持密钥版本管理与在线轮换（TD §5.3.4 / UI-18）。
 *
 * <p>新密文格式 {@code v<ver>:<base64(iv|ct|tag)>}，同时向下兼容历史无前缀密文。</p>
 */
@Component
public class SecretCodec {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String KEY_SETTING = "console.secret.key";
    private static final String VERSION_SETTING = "console.secret.key.version";
    private static final String VERSION_KEY_PREFIX = "console.secret.key.v";

    private final JdbcTemplate jdbc;
    private final Map<Integer, byte[]> keyCache = new ConcurrentHashMap<>();
    private volatile Integer currentVersion;

    public SecretCodec(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int currentKeyVersion() {
        Integer ver = currentVersion;
        if (ver != null) {
            return ver;
        }
        synchronized (this) {
            if (currentVersion != null) {
                return currentVersion;
            }
            List<String> rows = jdbc.queryForList(
                    "SELECT value FROM sys_setting WHERE key = ?", String.class, VERSION_SETTING);
            int parsed = 1;
            if (!rows.isEmpty()) {
                try {
                    parsed = Math.max(1, Integer.parseInt(rows.get(0).trim()));
                } catch (NumberFormatException ignored) {
                    parsed = 1;
                }
            } else {
                jdbc.update(
                        "INSERT OR IGNORE INTO sys_setting(key, value, updated_at) VALUES (?, '1', datetime('now'))",
                        VERSION_SETTING);
            }
            currentVersion = parsed;
            return parsed;
        }
    }

    public String encrypt(String plain) {
        if (plain == null || plain.isBlank()) {
            return null;
        }
        int ver = currentKeyVersion();
        return "v" + ver + ":" + encryptWithKey(plain, keyForVersion(ver));
    }

    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        int ver = 1;
        String base64 = stored;
        if (stored.startsWith("v")) {
            int colon = stored.indexOf(':');
            if (colon > 1) {
                try {
                    ver = Integer.parseInt(stored.substring(1, colon));
                    base64 = stored.substring(colon + 1);
                } catch (NumberFormatException ignored) {
                    ver = 1;
                    base64 = stored;
                }
            }
        }
        return decryptWithKey(base64, keyForVersion(ver));
    }

    /**
     * 生成新版本 SM4 密钥并重加密所有受保护凭据表，保留旧密钥版本记录以保障原子回退能力。
     */
    public synchronized Map<String, Object> rotateKey() {
        int oldVersion = currentKeyVersion();
        byte[] oldKey = keyForVersion(oldVersion);
        int newVersion = oldVersion + 1;

        // 确保旧版本密钥也留存版本化键，避免历史密文解密失败
        List<String> oldRaw = jdbc.queryForList(
                "SELECT value FROM sys_setting WHERE key = ?", String.class, KEY_SETTING);
        if (!oldRaw.isEmpty()) {
            upsertSetting(VERSION_KEY_PREFIX + oldVersion, oldRaw.get(0));
        }

        byte[] newRaw = new byte[32];
        RANDOM.nextBytes(newRaw);
        String newRawB64 = Base64.getEncoder().encodeToString(newRaw);
        byte[] newKey = deriveSm4Key(newRaw);

        upsertSetting(VERSION_KEY_PREFIX + newVersion, newRawB64);
        upsertSetting(KEY_SETTING, newRawB64);
        upsertSetting(VERSION_SETTING, Integer.toString(newVersion));
        keyCache.put(oldVersion, oldKey);
        keyCache.put(newVersion, newKey);
        currentVersion = newVersion;

        int reencrypted = 0;
        reencrypted += reencryptTable("sys_datasource", "id", "password_cipher");
        reencrypted += reencryptTable("sys_infra", "id", "secret_cipher");
        reencrypted += reencryptTable("sys_secret", "id", "cipher_text");
        reencrypted += reencryptTable("sys_iam_channel", "id", "secret_cipher");
        reencrypted += reencryptTable("sys_org_idp", "id", "secret_cipher");
        reencrypted += reencryptTable("sys_notify_channel", "id", "secret_cipher");

        jdbc.update("UPDATE sys_secret SET key_version = ?, rotated_at = datetime('now')", newVersion);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("previousVersion", oldVersion);
        result.put("currentVersion", newVersion);
        result.put("reencryptedCount", reencrypted);
        return result;
    }

    public Map<String, Object> secretSummary() {
        int ver = currentKeyVersion();
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("datasources", countNonNull("sys_datasource", "password_cipher"));
        counts.put("datasourceNodes", countNonNull("sys_secret", "cipher_text"));
        counts.put("infrastructure", countNonNull("sys_infra", "secret_cipher"));
        counts.put("iamChannels", countNonNull("sys_iam_channel", "secret_cipher"));
        counts.put("orgIdps", countNonNull("sys_org_idp", "secret_cipher"));
        counts.put("notifications", countNonNull("sys_notify_channel", "secret_cipher"));
        int total = counts.values().stream().mapToInt(v -> ((Number) v).intValue()).sum();

        List<String> updated = jdbc.queryForList(
                "SELECT updated_at FROM sys_setting WHERE key = ?", String.class, VERSION_SETTING);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("algorithm", "SM4-GCM-128");
        result.put("keyVersion", ver);
        result.put("lastRotatedAt", updated.isEmpty() ? null : updated.get(0));
        result.put("protectedCount", total);
        result.put("breakdown", counts);
        return result;
    }

    private int reencryptTable(String table, String idCol, String cipherCol) {
        if (!tableHasColumn(table, cipherCol)) {
            return 0;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT " + idCol + " AS id, " + cipherCol + " AS cipher FROM " + table
                        + " WHERE " + cipherCol + " IS NOT NULL AND " + cipherCol + " <> ''");
        int count = 0;
        for (Map<String, Object> row : rows) {
            String plain = decrypt(String.valueOf(row.get("cipher")));
            String fresh = encrypt(plain);
            jdbc.update("UPDATE " + table + " SET " + cipherCol + " = ? WHERE " + idCol + " = ?",
                    fresh, row.get("id"));
            count++;
        }
        return count;
    }

    private int countNonNull(String table, String cipherCol) {
        if (!tableHasColumn(table, cipherCol)) {
            return 0;
        }
        Integer c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE " + cipherCol + " IS NOT NULL AND " + cipherCol + " <> ''",
                Integer.class);
        return c == null ? 0 : c;
    }

    private boolean tableHasColumn(String table, String col) {
        try {
            List<Map<String, Object>> cols = jdbc.queryForList("PRAGMA table_info(" + table + ")");
            return cols.stream().anyMatch(c -> col.equalsIgnoreCase(String.valueOf(c.get("name"))));
        } catch (Exception ignored) {
            return false;
        }
    }

    private String encryptWithKey(String plain, byte[] keyBytes) {
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        GCMBlockCipher cipher = new GCMBlockCipher(new SM4Engine());
        cipher.init(true, new AEADParameters(new KeyParameter(keyBytes), 128, iv));
        byte[] input = plain.getBytes(StandardCharsets.UTF_8);
        byte[] output = new byte[cipher.getOutputSize(input.length)];
        int len = cipher.processBytes(input, 0, input.length, output, 0);
        try {
            len += cipher.doFinal(output, len);
        } catch (Exception e) {
            throw new IllegalStateException("SM4 加密失败", e);
        }
        byte[] packed = new byte[iv.length + len];
        System.arraycopy(iv, 0, packed, 0, iv.length);
        System.arraycopy(output, 0, packed, iv.length, len);
        return Base64.getEncoder().encodeToString(packed);
    }

    private String decryptWithKey(String base64, byte[] keyBytes) {
        byte[] packed = Base64.getDecoder().decode(base64);
        byte[] iv = Arrays.copyOfRange(packed, 0, 12);
        GCMBlockCipher cipher = new GCMBlockCipher(new SM4Engine());
        cipher.init(false, new AEADParameters(new KeyParameter(keyBytes), 128, iv));
        byte[] output = new byte[cipher.getOutputSize(packed.length - 12)];
        int len = cipher.processBytes(packed, 12, packed.length - 12, output, 0);
        try {
            len += cipher.doFinal(output, len);
        } catch (Exception e) {
            throw new IllegalStateException("SM4 解密失败", e);
        }
        return new String(output, 0, len, StandardCharsets.UTF_8);
    }

    private byte[] keyForVersion(int ver) {
        byte[] cached = keyCache.get(ver);
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            cached = keyCache.get(ver);
            if (cached != null) {
                return cached;
            }
            List<String> rows = jdbc.queryForList(
                    "SELECT value FROM sys_setting WHERE key = ?", String.class, VERSION_KEY_PREFIX + ver);
            if (rows.isEmpty()) {
                rows = jdbc.queryForList(
                        "SELECT value FROM sys_setting WHERE key = ?", String.class, KEY_SETTING);
            }
            if (rows.isEmpty()) {
                byte[] raw = new byte[32];
                RANDOM.nextBytes(raw);
                String encoded = Base64.getEncoder().encodeToString(raw);
                upsertSetting(KEY_SETTING, encoded);
                upsertSetting(VERSION_KEY_PREFIX + ver, encoded);
                rows = List.of(encoded);
            }
            byte[] derived = deriveSm4Key(Base64.getDecoder().decode(rows.get(0)));
            keyCache.put(ver, derived);
            return derived;
        }
    }

    private void upsertSetting(String key, String value) {
        int updated = jdbc.update(
                "UPDATE sys_setting SET value = ?, updated_at = datetime('now') WHERE key = ?",
                value, key);
        if (updated == 0) {
            jdbc.update(
                    "INSERT INTO sys_setting(key, value, updated_at) VALUES (?, ?, datetime('now'))",
                    key, value);
        }
    }

    private byte[] deriveSm4Key(byte[] raw) {
        if (raw.length == 16) {
            return raw;
        }
        SM3Digest digest = new SM3Digest();
        digest.update(raw, 0, raw.length);
        byte[] out = new byte[32];
        digest.doFinal(out, 0);
        return Arrays.copyOf(out, 16);
    }
}
