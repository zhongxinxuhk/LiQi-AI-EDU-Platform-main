package cn.sec.hn.lqedu.ai.model;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ModelRepository {
    private final JdbcTemplate jdbcTemplate;

    public ModelRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /* ── 提供商 ── */

    public List<ModelProviderRecord> listProviders() {
        return jdbcTemplate.query("""
                SELECT id, code, name, base_url, api_key_ref, enabled
                  FROM ai_model_provider
                 ORDER BY created_at ASC
                """, (rs, rowNum) -> new ModelProviderRecord(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("base_url"),
                rs.getString("api_key_ref"),
                rs.getBoolean("enabled")
        ));
    }

    public ModelProviderRecord createProvider(ModelProviderUpsertRequest request) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO ai_model_provider (id, code, name, base_url, api_key_ref)
                VALUES (?, ?, ?, ?, ?)
                """, id, request.code().trim(), request.name().trim(),
                blankToNull(request.baseUrl()), blankToNull(request.apiKeyRef()));
        return listProviders().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }

    public Optional<ModelProviderRecord> findProviderById(UUID id) {
        return listProviders().stream().filter(provider -> provider.id().equals(id)).findFirst();
    }

    public Optional<ModelProviderRecord> updateProviderStatus(UUID id, boolean enabled) {
        jdbcTemplate.update("""
                UPDATE ai_model_provider SET enabled = ?, updated_at = NOW() WHERE id = ?
                """, enabled, id);
        return findProviderById(id);
    }

    /* ── 模型 ── */

    public List<AiModelRecord> listModels() {
        return jdbcTemplate.query("""
                SELECT m.id, m.provider_id, m.code, m.name, m.max_tokens, m.enabled,
                       COALESCE(p.name, '') AS provider_name
                  FROM ai_model m
                  LEFT JOIN ai_model_provider p ON p.id = m.provider_id
                 ORDER BY m.created_at ASC
                """, (rs, rowNum) -> new AiModelRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("provider_id", UUID.class),
                rs.getString("provider_name"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getInt("max_tokens"),
                rs.getBoolean("enabled")
        ));
    }

    public List<AiModelRecord> listEnabledModels() {
        return listModels().stream().filter(AiModelRecord::enabled).toList();
    }

    public AiModelRecord createModel(AiModelUpsertRequest request) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO ai_model (id, provider_id, code, name, max_tokens)
                VALUES (?, ?, ?, ?, ?)
                """, id, request.providerId(), request.code().trim(), request.name().trim(),
                normalizeMaxTokens(request.maxTokens()));
        return listModels().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    /* ── Prompt 模板 ── */

    public List<PromptTemplateRecord> listPromptTemplates() {
        return jdbcTemplate.query("""
                SELECT id, code, title, template, status, created_by, created_at, updated_at
                  FROM ai_prompt_template
                 ORDER BY updated_at DESC
                """, (rs, rowNum) -> new PromptTemplateRecord(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("title"),
                rs.getString("template"),
                rs.getString("status"),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", java.time.OffsetDateTime.class),
                rs.getObject("updated_at", java.time.OffsetDateTime.class)
        ));
    }

    public PromptTemplateRecord createPromptTemplate(PromptTemplateUpsertRequest request, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO ai_prompt_template (id, code, title, template, created_by)
                VALUES (?, ?, ?, ?, ?)
                """, id, blankToNull(request.code()), request.title().trim(),
                request.template(), createdBy);
        return listPromptTemplates().stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
    }

    public Optional<PromptTemplateRecord> findPromptTemplateById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT id, code, title, template, status, created_by, created_at, updated_at
                      FROM ai_prompt_template
                     WHERE id = ?
                    """, (rs, rowNum) -> new PromptTemplateRecord(
                    rs.getObject("id", UUID.class),
                    rs.getString("code"),
                    rs.getString("title"),
                    rs.getString("template"),
                    rs.getString("status"),
                    rs.getObject("created_by", UUID.class),
                    rs.getObject("created_at", java.time.OffsetDateTime.class),
                    rs.getObject("updated_at", java.time.OffsetDateTime.class)
            ), id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    /* ── 调用审计 ── */

    public void insertCallLog(UUID userId, UUID providerId, UUID modelId, String prompt,
                              int inputTokens, int outputTokens, String status,
                              String error, int latencyMs) {
        jdbcTemplate.update("""
                INSERT INTO ai_model_call_log (
                    id, user_id, provider_id, model_id, prompt, input_tokens, output_tokens,
                    status, error, latency_ms
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), userId, providerId, modelId, prompt,
                inputTokens, outputTokens, status, error, latencyMs);
    }

    public record CallLogRow(
            UUID id, String userName, String modelName, String providerName, String prompt,
            int inputTokens, int outputTokens, String status, String error,
            int latencyMs, java.time.OffsetDateTime createdAt) {
    }

    public List<CallLogRow> listCallLogs(UUID userId, UUID modelId, int limit, int offset) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildCallLogWhere(userId, modelId, args);
        args.add(limit);
        args.add(offset);
        return jdbcTemplate.query("""
                SELECT l.id, l.prompt, l.input_tokens, l.output_tokens, l.status, l.error,
                       l.latency_ms, l.created_at,
                       COALESCE(u.display_name_zh, u.display_name_en, u.username, '未知用户') AS user_name,
                       COALESCE(m.name, '未知模型') AS model_name,
                       COALESCE(p.name, '-') AS provider_name
                  FROM ai_model_call_log l
                  LEFT JOIN app_user u ON u.id = l.user_id
                  LEFT JOIN ai_model m ON m.id = l.model_id
                  LEFT JOIN ai_model_provider p ON p.id = l.provider_id
                """ + where + """
                 ORDER BY l.created_at DESC
                 LIMIT ? OFFSET ?
                """, (rs, rowNum) -> new CallLogRow(
                rs.getObject("id", UUID.class),
                rs.getString("user_name"),
                rs.getString("model_name"),
                rs.getString("provider_name"),
                rs.getString("prompt"),
                rs.getInt("input_tokens"),
                rs.getInt("output_tokens"),
                rs.getString("status"),
                rs.getString("error"),
                rs.getInt("latency_ms"),
                rs.getObject("created_at", java.time.OffsetDateTime.class)
        ), args.toArray());
    }

    public long countCallLogs(UUID userId, UUID modelId) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildCallLogWhere(userId, modelId, args);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ai_model_call_log l" + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    /** Token 用量汇总（用于额度与成本统计）。 */
    public long[] sumTokens(UUID userId, UUID modelId) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildCallLogWhere(userId, modelId, args);
        return jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(l.input_tokens), 0) AS input_tokens,
                       COALESCE(SUM(l.output_tokens), 0) AS output_tokens
                  FROM ai_model_call_log l
                """ + where, (rs, rowNum) -> new long[]{rs.getLong("input_tokens"), rs.getLong("output_tokens")},
                args.toArray());
    }

    private String buildCallLogWhere(UUID userId, UUID modelId, List<Object> args) {
        List<String> clauses = new ArrayList<>();
        if (userId != null) {
            clauses.add("l.user_id = ?");
            args.add(userId);
        }
        if (modelId != null) {
            clauses.add("l.model_id = ?");
            args.add(modelId);
        }
        return clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
    }

    public Optional<PromptTemplateRecord> updatePromptTemplateStatus(UUID id, String status) {
        jdbcTemplate.update("""
                UPDATE ai_prompt_template
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return findPromptTemplateById(id);
    }

    /* ── 工具 ── */

    private static int normalizeMaxTokens(Integer value) {
        return value == null || value <= 0 ? 8192 : value;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}