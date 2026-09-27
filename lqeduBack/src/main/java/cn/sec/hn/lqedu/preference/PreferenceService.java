package cn.sec.hn.lqedu.preference;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 学生偏好服务：白名单 + 默认值 + 类型校验。
 *
 * <p>契约要点：
 * <ul>
 *   <li>读取永远返回 {@link PreferenceKey} 的全量键，缺省用后端默认值补齐；</li>
 *   <li>写入是「部分合并」，只校验并落库本次携带的键，未携带的键不动；</li>
 *   <li>未知键、类型不符、枚举越界一律 400；目标用户不是学生一律 404。</li>
 * </ul>
 *
 * <p>归属校验：接口挂在 {@code /api/admin/students/{studentId}/preferences}，
 * 后端只信任 {@code studentId}，前端 BFF 强制用会话里的 userId 填充该值，
 * 因此学生 A 无法读写学生 B 的偏好。
 */
@Service
public class PreferenceService {

    /**
     * 本模块涉及但下游尚未接入的能力，随响应一起下发给前端做「未接入」标注。
     *
     * <p>刻意不写「站内消息」——站内消息已由 {@code edu_notification} 真实落库；
     * 这里只声明偏好的「意愿」与「实际下发通道」之间的缺口。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "邮件 / 短信 / 企业微信 / 浏览器推送的实际下发：当前只持久化学生意愿，"
                    + "外部通道未接入（无 SMTP 出站编排与短信网关），第 7 期接入",
            "通知机器人（钉钉 / 企业微信 / 飞书 / Slack Webhook）：未接入机器人下发通道，第 7 期接入",
            "语音通知下发：未接入语音服务，当前仅记录开关",
            "隐私项（资料可见性 / 学习数据共享 / 在线状态）：已按选择保存，"
                    + "但尚无读取这些设置的对外展示面（他人主页、教师学情看板、在线状态接口），第 5 期接入"
    );

    private final PreferenceRepository repository;
    private final IamRepository iamRepository;

    public PreferenceService(PreferenceRepository repository, IamRepository iamRepository) {
        this.repository = repository;
        this.iamRepository = iamRepository;
    }

    /** 读取学生偏好；未设置过的键返回后端默认值。 */
    public PreferenceResponse getPreferences(UUID studentId) {
        requireStudent(studentId);
        return new PreferenceResponse(buildView(repository.findAll(studentId)), NOT_INTEGRATED);
    }

    /** 部分合并写入：只处理本次携带的键，返回合并后的全量视图。 */
    @Transactional
    public PreferenceResponse updatePreferences(UUID studentId, Map<String, Object> updates) {
        requireStudent(studentId);
        if (updates == null || updates.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "没有需要保存的偏好设置。");
        }
        for (Map.Entry<String, Object> entry : updates.entrySet()) {
            PreferenceKey key = PreferenceKey.byKey(entry.getKey())
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.BAD_REQUEST, "未知的偏好项：" + entry.getKey() + "。"));
            repository.upsert(studentId, key.key(), coerce(key, entry.getValue()));
        }
        return new PreferenceResponse(buildView(repository.findAll(studentId)), NOT_INTEGRATED);
    }

    /**
     * 合成对外视图：以 {@link PreferenceKey} 声明顺序为骨架，用库里的值覆盖默认值。
     *
     * <p>库里存在的键若类型不符（历史脏数据 / 人工改库），回落默认值而不是抛错，
     * 保证读取接口不会因为一条坏数据整体 500。
     */
    private Map<String, Object> buildView(Map<String, JsonNode> stored) {
        Map<String, Object> view = new LinkedHashMap<>();
        for (PreferenceKey key : PreferenceKey.values()) {
            JsonNode node = stored.get(key.key());
            view.put(key.key(), node == null ? key.defaultValue() : readStored(key, node));
        }
        return view;
    }

    private Object readStored(PreferenceKey key, JsonNode node) {
        if (key.kind() == PreferenceKind.BOOLEAN) {
            return node.isBoolean() ? node.asBoolean() : key.defaultValue();
        }
        String text = node.isTextual() ? node.asText() : null;
        if (text == null || !key.allowedValues().contains(text)) {
            return key.defaultValue();
        }
        return text;
    }

    /** 按声明类型校验并归一化写入值；不合法直接 400，不做静默降级。 */
    private static Object coerce(PreferenceKey key, Object raw) {
        if (raw == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "偏好项 " + key.key() + " 的值不能为空。");
        }
        if (key.kind() == PreferenceKind.BOOLEAN) {
            if (raw instanceof Boolean value) {
                return value;
            }
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "偏好项 " + key.key() + " 需要布尔值（true / false）。");
        }
        if (!(raw instanceof String text)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "偏好项 " + key.key() + " 需要字符串值。");
        }
        String normalized = text.trim().toUpperCase(Locale.ROOT);
        if (!key.allowedValues().contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "偏好项 " + key.key() + " 取值非法，允许：" + String.join(" / ", key.allowedValues()) + "。");
        }
        return normalized;
    }

    /**
     * 归属校验：目标用户必须存在且确实持有学生角色。
     *
     * <p>与第 1 期教师工作台同构 —— 避免任意 userId 被当作学生维度使用，
     * 也避免教师 / 管理员 id 误入学生偏好表。
     */
    private void requireStudent(UUID studentId) {
        if (studentId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少学生 ID。");
        }
        iamRepository.findUserById(studentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));
        if (!iamRepository.findRoles(studentId).contains(AuthRole.student)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该用户不是学生，无法访问学生偏好设置。");
        }
    }
}
