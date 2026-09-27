package cn.sec.hn.lqedu.preference;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用户偏好键白名单（唯一事实来源）。
 *
 * <p>三件事都只在后端定义，前端不做任何「猜测」：
 * <ol>
 *   <li><b>允许的键</b> —— 白名单之外的键一律 400，防止任意键写入；</li>
 *   <li><b>键的类型</b> —— {@link PreferenceKind}，写入时按类型校验；</li>
 *   <li><b>默认值</b> —— {@link #defaultValue()}，用户从未改过任何开关时，
 *       读取接口返回的也是这套默认值，前端不需要自己写死一份「初始状态」。</li>
 * </ol>
 *
 * <p>命名分组与前端页面一一对应：
 * <ul>
 *   <li>{@code notify.*}  —— 通知类型开关（基础设置页）</li>
 *   <li>{@code channel.*} —— 接收渠道开关（接收方式页）</li>
 *   <li>{@code voice.*}   —— 语音通知与免打扰（语音通知页）</li>
 *   <li>{@code privacy.*} —— 隐私可见性（隐私设置区）</li>
 * </ul>
 */
public enum PreferenceKey {

    /* ── 通知类型（基础设置） ── */
    NOTIFY_COURSE("notify.course", PreferenceKind.BOOLEAN, Boolean.TRUE, null),
    NOTIFY_EXPERIMENT("notify.experiment", PreferenceKind.BOOLEAN, Boolean.TRUE, null),
    NOTIFY_SYSTEM("notify.system", PreferenceKind.BOOLEAN, Boolean.TRUE, null),
    NOTIFY_APPROVAL("notify.approval", PreferenceKind.BOOLEAN, Boolean.TRUE, null),
    /** 竞赛通知：默认关闭，避免给学生默认开启非教学必需的消息。 */
    NOTIFY_COMPETITION("notify.competition", PreferenceKind.BOOLEAN, Boolean.FALSE, null),
    NOTIFY_GRADE("notify.grade", PreferenceKind.BOOLEAN, Boolean.TRUE, null),

    /* ── 接收渠道（接收方式） ── */
    CHANNEL_INAPP("channel.inapp", PreferenceKind.BOOLEAN, Boolean.TRUE, null),
    CHANNEL_EMAIL("channel.email", PreferenceKind.BOOLEAN, Boolean.FALSE, null),
    CHANNEL_SMS("channel.sms", PreferenceKind.BOOLEAN, Boolean.FALSE, null),
    CHANNEL_WECOM("channel.wecom", PreferenceKind.BOOLEAN, Boolean.FALSE, null),
    CHANNEL_BROWSER("channel.browser", PreferenceKind.BOOLEAN, Boolean.TRUE, null),

    /* ── 语音通知 ── */
    VOICE_ENABLED("voice.enabled", PreferenceKind.BOOLEAN, Boolean.FALSE, null),
    /** 免打扰：默认开启，对应前端「22:00 - 08:00 不打扰」。 */
    VOICE_DND("voice.dnd", PreferenceKind.BOOLEAN, Boolean.TRUE, null),
    VOICE_URGENT_ONLY("voice.urgentOnly", PreferenceKind.BOOLEAN, Boolean.FALSE, null),

    /* ── 隐私 ── */
    PRIVACY_PROFILE_VISIBILITY("privacy.profileVisibility", PreferenceKind.ENUM, "SCHOOL",
            List.of("ALL", "SCHOOL", "NONE")),
    PRIVACY_LEARNING_DATA("privacy.learningData", PreferenceKind.BOOLEAN, Boolean.TRUE, null),
    PRIVACY_ACTIVITY_STATUS("privacy.activityStatus", PreferenceKind.BOOLEAN, Boolean.TRUE, null);

    private static final Map<String, PreferenceKey> BY_KEY = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(PreferenceKey::key, Function.identity()));

    private final String key;
    private final PreferenceKind kind;
    private final Object defaultValue;
    private final List<String> allowedValues;

    PreferenceKey(String key, PreferenceKind kind, Object defaultValue, List<String> allowedValues) {
        this.key = key;
        this.kind = kind;
        this.defaultValue = defaultValue;
        this.allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
    }

    /** 落库与接口传输使用的键名，形如 {@code notify.course}。 */
    public String key() {
        return key;
    }

    public PreferenceKind kind() {
        return kind;
    }

    /** 用户未设置过该键时的返回值；类型与 {@link #kind()} 一致。 */
    public Object defaultValue() {
        return defaultValue;
    }

    /** 仅 {@link PreferenceKind#ENUM} 有值；{@link PreferenceKind#BOOLEAN} 返回空列表。 */
    public List<String> allowedValues() {
        return allowedValues;
    }

    /** 按键名反查；未知键返回 {@link Optional#empty()} 由上层转 400。 */
    public static Optional<PreferenceKey> byKey(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_KEY.get(key.trim()));
    }
}
