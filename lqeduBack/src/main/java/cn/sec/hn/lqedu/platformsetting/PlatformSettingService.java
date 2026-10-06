package cn.sec.hn.lqedu.platformsetting;

import cn.sec.hn.lqedu.iam.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 平台设置服务：白名单 + 类型 / 长度 / 范围校验 + 四组视图合成。
 *
 * <p>读取永远返回四组全量视图：库中缺省的键回落未配置口径，前端不写死初始状态。
 * 写入是「全量保存」：本次提交内为 null / 空串的项删除对应行（回到未配置），
 * 其余校验后幂等 upsert；四组必须全部携带，缺组 400。写入包在一个事务里，
 * 中途校验失败不会留下半套配置。
 *
 * <p><b>与「未接入」的关系</b>：本表只持久化平台配置。通知下发通道、认证策略
 * 执行链路、外观下发链路均未接入 —— 由 {@link #NOT_INTEGRATED} 随响应声明，
 * 前端原样标注，绝不把「已保存」冒充成「已生效」。
 */
@Service
public class PlatformSettingService {

    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_URL_LENGTH = 300;
    private static final int MAX_EMAIL_LENGTH = 200;
    private static final int MAX_ICP_LENGTH = 100;
    private static final int MIN_SESSION_TIMEOUT_MINUTES = 1;
    private static final int MAX_SESSION_TIMEOUT_MINUTES = 1440;
    private static final int MIN_LOGIN_ATTEMPTS = 1;
    private static final int MAX_LOGIN_ATTEMPTS = 100;

    /** 宽松邮箱格式：本地部分@域名含点，不含空白。 */
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /**
     * 本模块涉及但下游尚未接入的能力，随响应一起下发给前端做「未接入」标注。
     *
     * <p>刻意与「已接入」的事实分列：站内通知通道已可用（真实落库），
     * 而邮件编排 / 短信网关、认证策略执行、外观下发都还没有读取这些配置的链路，
     * 必须显式声明缺口的边界。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "通知下发通道：站内通知通道已可用；邮件通知编排与短信网关未接入，开关当前仅记录平台配置（第 7 期接入）",
            "安全策略执行：会话超时 / 最大登录尝试次数 / 双因素认证尚未由认证与登录链路读取执行，当前仅记录平台配置",
            "外观下发链路：平台默认主题与主题色尚未下发到界面渲染（当前主题取自各浏览器本地偏好），当前仅记录平台配置"
    );

    private final PlatformSettingRepository repository;

    public PlatformSettingService(PlatformSettingRepository repository) {
        this.repository = repository;
    }

    /** 读取四组全量视图；未配置的键回落未配置口径。 */
    public PlatformSettingsResponse get() {
        Map<String, JsonNode> stored = repository.findAll();
        return new PlatformSettingsResponse(
                !stored.isEmpty(),
                new PlatformSettingsResponse.BasicSettings(
                        text(stored, PlatformSettingKey.BASIC_PLATFORM_NAME),
                        text(stored, PlatformSettingKey.BASIC_PLATFORM_URL),
                        text(stored, PlatformSettingKey.BASIC_ADMIN_EMAIL),
                        text(stored, PlatformSettingKey.BASIC_ICP_NUMBER)),
                new PlatformSettingsResponse.NotificationSettings(
                        bool(stored, PlatformSettingKey.NOTIFICATION_EMAIL_ENABLED),
                        bool(stored, PlatformSettingKey.NOTIFICATION_SMS_ENABLED),
                        bool(stored, PlatformSettingKey.NOTIFICATION_SYSTEM_ENABLED)),
                new PlatformSettingsResponse.SecuritySettings(
                        integer(stored, PlatformSettingKey.SECURITY_SESSION_TIMEOUT_MINUTES),
                        integer(stored, PlatformSettingKey.SECURITY_MAX_LOGIN_ATTEMPTS),
                        bool(stored, PlatformSettingKey.SECURITY_TWO_FACTOR_ENABLED)),
                new PlatformSettingsResponse.AppearanceSettings(
                        enumValue(stored, PlatformSettingKey.APPEARANCE_DEFAULT_THEME),
                        enumValue(stored, PlatformSettingKey.APPEARANCE_PRIMARY_COLOR)),
                NOT_INTEGRATED);
    }

    /** 全量保存四组配置；组缺省 400，组内 null / 空串表示清除该项。 */
    @Transactional
    public PlatformSettingsResponse update(PlatformSettingsRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少请求体。");
        }
        requireGroup(request.basic(), "基础设置（basic）");
        requireGroup(request.notifications(), "通知设置（notifications）");
        requireGroup(request.security(), "安全设置（security）");
        requireGroup(request.appearance(), "外观设置（appearance）");

        PlatformSettingsRequest.BasicPayload basic = request.basic();
        applyText(PlatformSettingKey.BASIC_PLATFORM_NAME, basic.platformName(), MAX_NAME_LENGTH, "平台名称");
        applyUrl(basic.platformUrl());
        applyEmail(basic.adminEmail());
        applyText(PlatformSettingKey.BASIC_ICP_NUMBER, basic.icpNumber(), MAX_ICP_LENGTH, "ICP 备案号");

        PlatformSettingsRequest.NotificationPayload notifications = request.notifications();
        applyBoolean(PlatformSettingKey.NOTIFICATION_EMAIL_ENABLED, notifications.emailEnabled());
        applyBoolean(PlatformSettingKey.NOTIFICATION_SMS_ENABLED, notifications.smsEnabled());
        applyBoolean(PlatformSettingKey.NOTIFICATION_SYSTEM_ENABLED, notifications.systemEnabled());

        PlatformSettingsRequest.SecurityPayload security = request.security();
        applyInteger(PlatformSettingKey.SECURITY_SESSION_TIMEOUT_MINUTES, security.sessionTimeoutMinutes(),
                MIN_SESSION_TIMEOUT_MINUTES, MAX_SESSION_TIMEOUT_MINUTES, "会话超时", "分钟");
        applyInteger(PlatformSettingKey.SECURITY_MAX_LOGIN_ATTEMPTS, security.maxLoginAttempts(),
                MIN_LOGIN_ATTEMPTS, MAX_LOGIN_ATTEMPTS, "最大登录尝试次数", "次");
        applyBoolean(PlatformSettingKey.SECURITY_TWO_FACTOR_ENABLED, security.twoFactorEnabled());

        PlatformSettingsRequest.AppearancePayload appearance = request.appearance();
        applyEnum(PlatformSettingKey.APPEARANCE_DEFAULT_THEME, appearance.defaultTheme(), "默认主题");
        applyEnum(PlatformSettingKey.APPEARANCE_PRIMARY_COLOR, appearance.primaryColor(), "主题色");

        return get();
    }

    /* ══════════════════════════════════════════════════════════════════
       读取侧：按声明类型归一化；类型不符（历史脏数据 / 人工改库）回落未配置口径
       ══════════════════════════════════════════════════════════════════ */

    private static String text(Map<String, JsonNode> stored, PlatformSettingKey key) {
        JsonNode node = stored.get(key.key());
        return node != null && node.isTextual() ? node.asText() : "";
    }

    private static boolean bool(Map<String, JsonNode> stored, PlatformSettingKey key) {
        JsonNode node = stored.get(key.key());
        return node != null && node.isBoolean() && node.asBoolean();
    }

    private static Integer integer(Map<String, JsonNode> stored, PlatformSettingKey key) {
        JsonNode node = stored.get(key.key());
        return node != null && node.isNumber() ? node.asInt() : null;
    }

    private static String enumValue(Map<String, JsonNode> stored, PlatformSettingKey key) {
        JsonNode node = stored.get(key.key());
        if (node == null || !node.isTextual()) {
            return null;
        }
        String value = node.asText();
        return key.allowedValues().contains(value) ? value : null;
    }

    /* ══════════════════════════════════════════════════════════════════
       写入侧：null / 空串 = 清除；不合法直接 400，不做静默降级
       ══════════════════════════════════════════════════════════════════ */

    private void applyText(PlatformSettingKey key, String raw, int maxLength, String label) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            repository.delete(key.key());
            return;
        }
        if (value.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, label + "长度不能超过 " + maxLength + " 个字符。");
        }
        repository.upsert(key.key(), value);
    }

    private void applyUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            repository.delete(PlatformSettingKey.BASIC_PLATFORM_URL.key());
            return;
        }
        if (value.length() > MAX_URL_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "平台地址长度不能超过 " + MAX_URL_LENGTH + " 个字符。");
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "平台地址需以 http:// 或 https:// 开头。");
        }
        repository.upsert(PlatformSettingKey.BASIC_PLATFORM_URL.key(), value);
    }

    private void applyEmail(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            repository.delete(PlatformSettingKey.BASIC_ADMIN_EMAIL.key());
            return;
        }
        if (value.length() > MAX_EMAIL_LENGTH || !EMAIL_PATTERN.matcher(value).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "管理员邮箱格式不正确。");
        }
        repository.upsert(PlatformSettingKey.BASIC_ADMIN_EMAIL.key(), value);
    }

    private void applyBoolean(PlatformSettingKey key, Boolean value) {
        if (value == null) {
            repository.delete(key.key());
            return;
        }
        repository.upsert(key.key(), value);
    }

    private void applyInteger(PlatformSettingKey key, Integer value, int min, int max, String label, String unit) {
        if (value == null) {
            repository.delete(key.key());
            return;
        }
        if (value < min || value > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    label + "需在 " + min + " 到 " + max + " " + unit + "之间。");
        }
        repository.upsert(key.key(), value);
    }

    private void applyEnum(PlatformSettingKey key, String raw, String label) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            repository.delete(key.key());
            return;
        }
        if (!key.allowedValues().contains(value)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    label + "取值非法，允许：" + String.join(" / ", key.allowedValues()) + "。");
        }
        repository.upsert(key.key(), value);
    }

    private static void requireGroup(Object group, String label) {
        if (group == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少配置分组：" + label + "。");
        }
    }
}
