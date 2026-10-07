package cn.sec.hn.lqedu.iam;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * 两步验证服务（P1-20 收口）：TOTP 登记 / 确认启用 / 登录期校验 / 关闭。
 *
 * <p>安全口径：
 * <ul>
 *   <li>密钥（Base32）只在登记阶段回显一次，状态查询与其余接口都不返回；</li>
 *   <li>备用码只在启用成功时回显一次，库中只留 BCrypt 哈希，消费即置 {@code used_at}；</li>
 *   <li>登录期校验失败按账号计数，连续 {@value #MAX_FAILED_ATTEMPTS} 次锁定
 *       {@value #LOCK_MINUTES} 分钟，避免 6 位验证码被在线暴力枚举；</li>
 *   <li>任何日志都不打印密钥 / 验证码 / 备用码（本类不持有 logger，即为约束）。</li>
 * </ul>
 *
 * <p>并发口径：所有读写状态的方法都是 {@code @Transactional} 且以
 * {@code SELECT ... FOR UPDATE} 进入，同一账号的并发校验会串行化，
 * 「计数 +1」不会丢更新。
 */
@Service
public class TwoFactorService {

    /** 连续失败达到该次数后临时锁定。 */
    static final int MAX_FAILED_ATTEMPTS = 5;
    /** 锁定时长。 */
    static final Duration LOCK_DURATION = Duration.ofMinutes(10);
    static final int LOCK_MINUTES = (int) LOCK_DURATION.toMinutes();
    /** TOTP 密钥长度（字节）：20 字节 = 160 bit，正是 RFC 4226 推荐的 SHA1 档。 */
    static final int SECRET_BYTES = 20;
    /** 备用码：10 个 / 每个 10 位，取自 32 字符表约 50 bit 熵。 */
    static final int BACKUP_CODE_COUNT = 10;
    static final int BACKUP_CODE_LENGTH = 10;
    /** 去掉了易混淆字符（I、O、0、1）的 32 字符表。 */
    static final String BACKUP_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    /** 认证器 App 中展示的发行方名称。 */
    static final String ISSUER = "LiQi-AI-EDU";
    static final String STATUS_PENDING = "PENDING";
    static final String STATUS_ENABLED = "ENABLED";

    private final TwoFactorRepository repository;
    private final IamRepository iamRepository;
    private final SecureRandom secureRandom = new SecureRandom();
    private final BCryptPasswordEncoder backupCodeEncoder = new BCryptPasswordEncoder(10);

    public TwoFactorService(TwoFactorRepository repository, IamRepository iamRepository) {
        this.repository = repository;
        this.iamRepository = iamRepository;
    }

    /** 状态查询：enabled / pending / 启用时间 / 未消费备用码数量。 */
    public TwoFactorStatusResponse status(UUID userId) {
        requireUser(userId);
        Optional<TwoFactorRepository.TwoFactorRow> found = repository.find(userId);
        boolean enabled = found.isPresent() && STATUS_ENABLED.equals(found.get().status());
        boolean pending = found.isPresent() && STATUS_PENDING.equals(found.get().status());
        return new TwoFactorStatusResponse(
                enabled,
                pending,
                enabled ? found.get().enabledAt() : null,
                enabled ? repository.countUnusedBackupCodes(userId) : 0
        );
    }

    /** 生成（或重新生成）待确认密钥。已启用时返回 409，须先关闭再重新登记。 */
    @Transactional
    public TwoFactorEnrollResponse enroll(UUID userId) {
        UserRecord user = requireUser(userId);
        Optional<TwoFactorRepository.TwoFactorRow> found = repository.findForUpdate(userId);
        if (found.isPresent() && STATUS_ENABLED.equals(found.get().status())) {
            throw new ApiException(HttpStatus.CONFLICT, "两步验证已开启；如需重新绑定，请先关闭后再开启。");
        }

        byte[] secretBytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(secretBytes);
        String secret = Base32Codec.encode(secretBytes);
        repository.upsertPending(userId, secret);
        // 上一次登记若遗留备用码（理论上不会），随重新登记一并作废
        repository.deleteBackupCodes(userId);

        String label = urlEncode(ISSUER + ":" + user.username());
        String uri = "otpauth://totp/" + label
                + "?secret=" + secret
                + "&issuer=" + urlEncode(ISSUER)
                + "&algorithm=" + TotpGenerator.ALGORITHM
                + "&digits=" + TotpGenerator.DIGITS
                + "&period=" + TotpGenerator.PERIOD_SECONDS;
        return new TwoFactorEnrollResponse(secret, uri, ISSUER, user.username(),
                TotpGenerator.DIGITS, TotpGenerator.PERIOD_SECONDS, TotpGenerator.ALGORITHM);
    }

    /** 用一次有效验证码确认登记；成功即启用并返回一次性备用码明文。 */
    @Transactional
    public TwoFactorConfirmResponse confirm(UUID userId, String rawCode) {
        requireUser(userId);
        TwoFactorRepository.TwoFactorRow row = repository.findForUpdate(userId)
                .filter(candidate -> STATUS_PENDING.equals(candidate.status()))
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
                        "没有待确认的两步验证登记，请先重新获取密钥。"));

        String code = clean(rawCode);
        if (code == null || !TotpGenerator.verify(row.secret(), code, Instant.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "验证码无效或已过期，请核对设备时间后重试。");
        }

        OffsetDateTime enabledAt = OffsetDateTime.now();
        List<String> plainCodes = generateBackupCodes();
        repository.replaceBackupCodes(userId, plainCodes.stream().map(backupCodeEncoder::encode).toList());
        repository.enable(userId, enabledAt);
        return new TwoFactorConfirmResponse(plainCodes, enabledAt);
    }

    /** 关闭两步验证：需一次有效验证码（TOTP 或未消费备用码）。 */
    @Transactional
    public void disable(UUID userId, String rawCode) {
        requireUser(userId);
        TwoFactorRepository.TwoFactorRow row = repository.findForUpdate(userId)
                .filter(candidate -> STATUS_ENABLED.equals(candidate.status()))
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "两步验证未开启，无需关闭。"));

        OffsetDateTime now = OffsetDateTime.now();
        if (isLocked(row, now)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_LOCKED", "验证码错误次数过多，请稍后再试。");
        }
        if (!matchesCredential(userId, row, rawCode, now)) {
            recordFailureOrThrow(userId, row, now, HttpStatus.BAD_REQUEST,
                    "验证码错误次数过多，请稍后再试。",
                    "验证码无效或已过期。");
        }
        repository.deleteAll(userId);
    }

    /**
     * 登录期校验（供 {@link IamService#passwordLogin} 调用）。
     *
     * <p>只有 {@code ENABLED} 状态才拦截；未开启或仍在登记中的账号直接放行。
     * 缺码抛 {@code TWO_FACTOR_REQUIRED}（BFF 据此把登录推进到第二步），
     * 错码 / 锁定分别抛 {@code TWO_FACTOR_INVALID} / {@code TWO_FACTOR_LOCKED}，
     * 机器码经 {@link ApiErrorResponse#code()} 透出，BFF 不靠文案分支。
     */
    @Transactional
    public void enforceLogin(UUID userId, String rawCode) {
        Optional<TwoFactorRepository.TwoFactorRow> found = repository.findForUpdate(userId);
        if (found.isEmpty() || !STATUS_ENABLED.equals(found.get().status())) {
            return;
        }
        TwoFactorRepository.TwoFactorRow row = found.get();
        OffsetDateTime now = OffsetDateTime.now();
        if (isLocked(row, now)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "TWO_FACTOR_LOCKED",
                    "验证码错误次数过多，请 " + LOCK_MINUTES + " 分钟后再试。");
        }
        if (clean(rawCode) == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "TWO_FACTOR_REQUIRED",
                    "该账号已开启两步验证，请输入验证码。");
        }
        if (matchesCredential(userId, row, rawCode, now)) {
            repository.clearFailures(userId);
            return;
        }
        recordFailureOrThrow(userId, row, now, HttpStatus.UNAUTHORIZED,
                "验证码错误次数过多，账号已锁定 " + LOCK_MINUTES + " 分钟。",
                "两步验证码无效或已过期。");
    }

    /* ══════════════════════ 内部辅助 ══════════════════════ */

    private boolean isLocked(TwoFactorRepository.TwoFactorRow row, OffsetDateTime now) {
        return row.lockedUntil() != null && row.lockedUntil().isAfter(now);
    }

    /** TOTP 或未消费备用码任一命中即为有效；备用码命中即消费。 */
    private boolean matchesCredential(UUID userId, TwoFactorRepository.TwoFactorRow row, String rawCode, OffsetDateTime now) {
        String code = clean(rawCode);
        if (code == null) {
            return false;
        }
        if (TotpGenerator.verify(row.secret(), code, Instant.now())) {
            return true;
        }
        return consumeBackupCode(userId, code, now);
    }

    private boolean consumeBackupCode(UUID userId, String code, OffsetDateTime now) {
        String canonical = canonicalBackupCode(code);
        if (canonical == null) {
            return false;
        }
        for (String hash : repository.findUnusedBackupCodeHashes(userId)) {
            if (backupCodeEncoder.matches(canonical, hash)) {
                return repository.markBackupCodeUsed(userId, hash, now) == 1;
            }
        }
        return false;
    }

    /**
     * 记一次失败并在达到阈值时锁定。
     *
     * <p>锁过期后的第一次失败把计数重置为 1（而不是继续累加），使「等满 10 分钟」
     * 确实换回完整的重试预算。锁定 / 未锁定两条错误文案由调用方按场景给定。
     */
    private void recordFailureOrThrow(UUID userId, TwoFactorRepository.TwoFactorRow row, OffsetDateTime now,
                                      HttpStatus status, String lockedMessage, String invalidMessage) {
        boolean lockExpired = row.lockedUntil() != null && !row.lockedUntil().isAfter(now);
        int attempts = (lockExpired || row.failedAttempts() == 0) ? 1 : row.failedAttempts() + 1;
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            repository.updateFailure(userId, attempts, now.plus(LOCK_DURATION), now);
            throw new ApiException(status, "TWO_FACTOR_LOCKED", lockedMessage);
        }
        repository.updateFailure(userId, attempts, null, now);
        throw new ApiException(status, "TWO_FACTOR_INVALID", invalidMessage);
    }

    private List<String> generateBackupCodes() {
        List<String> codes = new ArrayList<>(BACKUP_CODE_COUNT);
        for (int index = 0; index < BACKUP_CODE_COUNT; index++) {
            StringBuilder code = new StringBuilder(BACKUP_CODE_LENGTH);
            for (int position = 0; position < BACKUP_CODE_LENGTH; position++) {
                code.append(BACKUP_ALPHABET.charAt(secureRandom.nextInt(BACKUP_ALPHABET.length())));
            }
            codes.add(code.toString());
        }
        return codes;
    }

    /** 备用码的规范形式：大写、去掉分组连字符与空白；不满足字符表或长度即视为非法。 */
    static String canonicalBackupCode(String raw) {
        if (raw == null) {
            return null;
        }
        StringBuilder normalized = new StringBuilder(BACKUP_CODE_LENGTH);
        for (char character : raw.toUpperCase(Locale.ROOT).toCharArray()) {
            if (character == '-' || character == ' ' || character == '\t') {
                continue;
            }
            if (BACKUP_ALPHABET.indexOf(character) < 0) {
                return null;
            }
            normalized.append(character);
        }
        return normalized.length() == BACKUP_CODE_LENGTH ? normalized.toString() : null;
    }

    private UserRecord requireUser(UUID userId) {
        if (userId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少用户 ID。");
        }
        return iamRepository.findUserById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}