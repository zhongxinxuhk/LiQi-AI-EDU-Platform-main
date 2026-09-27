package cn.sec.hn.lqedu.preference;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 用户偏好持久层（{@code app_user_preference}）。
 *
 * <p>该表为 {@code (user_id, pref_key)} 组合主键的键值表，{@code value} 列是 JSONB。
 * JSONB 的序列化 / 反序列化收在本层，向上只暴露 {@link JsonNode}，
 * 让 Service 专注于白名单与默认值，不关心 JSON 编解码细节。
 */
@Repository
public class PreferenceRepository {

    /** ObjectMapper 线程安全，且此处不需要 Spring 的定制配置，静态实例即可。 */
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbcTemplate;

    public PreferenceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 读取某用户的全部偏好。
     *
     * <p>{@code value::text} 拿到 JSONB 的文本表示再由 Jackson 解析，
     * 避免依赖驱动对 jsonb 类型的自定义映射。
     */
    public Map<String, JsonNode> findAll(UUID userId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT pref_key, value::text AS value_text
                  FROM app_user_preference
                 WHERE user_id = ?
                 ORDER BY pref_key
                """, userId);
        Map<String, JsonNode> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            result.put((String) row.get("pref_key"), readJson((String) row.get("value_text")));
        }
        return result;
    }

    /**
     * 幂等写入单个偏好键：不存在则插入，存在则覆盖 value 并刷新 updated_at。
     *
     * <p>用 {@code ON CONFLICT ... DO UPDATE} 而不是「先查后写」，
     * 避免并发保存时出现重复键异常；{@code ?::jsonb} 把字符串参数按 JSON 解析。
     */
    public void upsert(UUID userId, String prefKey, Object value) {
        jdbcTemplate.update("""
                INSERT INTO app_user_preference (user_id, pref_key, value)
                VALUES (?, ?, ?::jsonb)
                ON CONFLICT (user_id, pref_key)
                DO UPDATE SET value = EXCLUDED.value, updated_at = NOW()
                """, userId, prefKey, writeJson(value));
    }

    private static JsonNode readJson(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException ex) {
            // 库里出现非法 JSON 说明数据被外部污染，属于环境故障而非用户输入问题。
            throw new IllegalStateException("偏好值不是合法 JSON：" + text, ex);
        }
    }

    private static String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("偏好值无法序列化为 JSON：" + value, ex);
        }
    }
}
