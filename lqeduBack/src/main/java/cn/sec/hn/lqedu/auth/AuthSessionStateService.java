package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 登录会话状态服务（P1-12）：SM2 挑战与单设备登录占用的共享存储实现。
 *
 * <p>背景：两处状态原为 Next BFF 的进程内 Map —— 多实例部署时实例间互相不可见、
 * 重启即失效、过期挑战无人清理。现在统一落在 PG（{@code sys_auth_challenge} /
 * {@code sys_auth_active_login}），BFF 变为无状态调用方。
 *
 * <p>挑战的消费 / 清理使用数据库时钟（{@code NOW()}，安全判定单一时钟源）；单设备占位的
 * 时间戳与过期判定由应用时钟写入与比较（7 天粒度下多实例偏差可忽略，DB 时钟仍用于
 * purge 与 {@code updated_at} 审计列）。并发登录由咨询锁 + 行锁串行化（见
 * {@link ActiveLoginRepository#lockByKey(String)}）。
 */
@Service
public class AuthSessionStateService {

    /**
     * 挑战有效期上限（防御性）：前端当前按 2 分钟签发；这里封顶，
     * 防止调用方（或未来的改动）把有效期拉长到失去「一次性 + 短时效」的意义。
     */
    static final Duration MAX_CHALLENGE_TTL = Duration.ofMinutes(10);

    /**
     * 单设备占用有效期：与前端会话有效期对齐（{@code lqedu-frontend/lib/auth/session-token.ts}
     * 的 {@code SESSION_EXPIRY_MS} = 7 天；跨语言边界常量，改一侧必须改另一侧）。
     *
     * <p>旧实现的内存记录永不释放：用户换设备被拒后，即便原会话早已过期也一直无法登录。
     * TTL 让「占用随会话过期而释放」。
     */
    static final Duration ACTIVE_LOGIN_TTL = Duration.ofDays(7);

    private static final Set<String> LOGIN_ROLES = Set.of("student", "teacher", "admin");
    private static final int MAX_IDENTIFIER_LENGTH = 64;
    private static final int MAX_USERNAME_LENGTH = 128;
    private static final int MAX_DEVICE_LABEL_LENGTH = 128;

    private final AuthChallengeRepository challengeRepository;
    private final ActiveLoginRepository activeLoginRepository;

    public AuthSessionStateService(AuthChallengeRepository challengeRepository,
                                   ActiveLoginRepository activeLoginRepository) {
        this.challengeRepository = challengeRepository;
        this.activeLoginRepository = activeLoginRepository;
    }

    /** 登记一次性登录挑战；顺带清理已过期行（创建是低频动作，清理成本可忽略）。 */
    @Transactional
    public void createChallenge(String challengeId, String nonce, String role, OffsetDateTime expiresAt) {
        requireIdentifier(challengeId, "challengeId");
        requireIdentifier(nonce, "nonce");
        requireLoginRole(role);
        if (expiresAt == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少挑战有效期。");
        }
        OffsetDateTime now = OffsetDateTime.now();
        if (!expiresAt.isAfter(now)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "挑战有效期必须晚于当前时间。");
        }
        if (expiresAt.isAfter(now.plus(MAX_CHALLENGE_TTL))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "挑战有效期超出上限（10 分钟）。");
        }
        challengeRepository.purgeExpired();
        challengeRepository.insert(challengeId, nonce, role, expiresAt);
    }

    /** 消费挑战：一次性；不存在 / 已过期 / 非法 ID 一律返回空（调用方映射为「挑战已过期」）。 */
    @Transactional
    public Optional<ConsumedChallenge> consumeChallenge(String challengeId) {
        if (challengeId == null) {
            return Optional.empty();
        }
        String trimmed = challengeId.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_IDENTIFIER_LENGTH) {
            return Optional.empty();
        }
        return challengeRepository.consume(trimmed)
                .map(row -> new ConsumedChallenge(row.nonce(), row.role()));
    }

    /**
     * 单设备登录守卫：返回「放行」或「与哪个设备冲突」。
     *
     * <p>语义与旧内存实现一致：同设备重复登录 = 放行并刷新；异设备默认拒绝（携带对方
     * 设备标识与最近登录时间供页面展示）；{@code replaceExisting} = 顶掉旧设备。
     * 差异（本次修复）：过期行视为不存在（不再永久占用）；用户名归一化后比对
     * （trim + 小写，与旧 keyOf 的大小写不敏感语义一致）；占位键自 V25 起只含用户名
     * （role 由登录信封自选、不参与键，杜绝按 role 分裂占位绕过单设备）。
     */
    @Transactional
    public SessionGuardOutcome guardSingleDevice(String username, String role, String deviceId,
                                                 String deviceLabel, boolean replaceExisting) {
        String normalizedUsername = normalizeUsername(username);
        requireLoginRole(role);
        requireIdentifier(deviceId, "deviceId");
        String label = requireDeviceLabel(deviceLabel);

        activeLoginRepository.purgeExpired();
        activeLoginRepository.lockByKey(normalizedUsername);

        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plus(ACTIVE_LOGIN_TTL);
        Optional<ActiveLoginRepository.ActiveLoginRow> existing =
                activeLoginRepository.findForUpdate(normalizedUsername);
        if (existing.isPresent()) {
            ActiveLoginRepository.ActiveLoginRow row = existing.get();
            boolean occupiedByOtherDevice = row.expiresAt().isAfter(now) && !row.deviceId().equals(deviceId);
            if (occupiedByOtherDevice && !replaceExisting) {
                return SessionGuardOutcome.conflict(row.deviceLabel(), row.lastSeenAt());
            }
            activeLoginRepository.update(normalizedUsername, role, deviceId, label, now, expiresAt);
            return SessionGuardOutcome.permit();
        }
        activeLoginRepository.insert(normalizedUsername, role, deviceId, label, now, expiresAt);
        return SessionGuardOutcome.permit();
    }

    /**
     * 机会式清理的显式入口：挑战与占用各自的写入路径已内置清理（分开触发），
     * 本方法同时清两域，供运维 / 测试按需触发（未来接定时任务时也从这里进）。
     */
    public int purgeForMaintenance() {
        return challengeRepository.purgeExpired() + activeLoginRepository.purgeExpired();
    }
    private static String normalizeUsername(String username) {
        String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少用户名。");
        }
        if (normalized.length() > MAX_USERNAME_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户名过长。");
        }
        return normalized;
    }

    private static String requireDeviceLabel(String deviceLabel) {
        String label = deviceLabel == null ? "" : deviceLabel.trim();
        if (label.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少设备标识（deviceLabel）。");
        }
        if (label.length() > MAX_DEVICE_LABEL_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "设备标识过长。");
        }
        return label;
    }

    private static void requireIdentifier(String value, String field) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少 " + field + "。");
        }
        if (trimmed.length() > MAX_IDENTIFIER_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, field + " 过长。");
        }
    }

    private static void requireLoginRole(String role) {
        if (role == null || !LOGIN_ROLES.contains(role)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "登录角色不合法。");
        }
    }

    /** 消费成功的挑战内容（nonce / role 供 BFF 校验信封完整性）。 */
    public record ConsumedChallenge(String nonce, String role) {
    }

    /** 守卫结论：allowed = 放行；否则携带占用方设备标识与最近登录时间。 */
    public record SessionGuardOutcome(boolean allowed, String deviceLabel, OffsetDateTime lastSeenAt) {

        static SessionGuardOutcome permit() {
            return new SessionGuardOutcome(true, null, null);
        }

        static SessionGuardOutcome conflict(String deviceLabel, OffsetDateTime lastSeenAt) {
            return new SessionGuardOutcome(false, deviceLabel, lastSeenAt);
        }
    }
}