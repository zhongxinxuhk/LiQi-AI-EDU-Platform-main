package cn.sec.hn.lqedu.ai.model;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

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
                    user_id, provider_id, model_id, prompt, input_tokens, output_tokens,
                    status, error, latency_ms
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, userId, providerId, modelId, prompt, inputTokens, outputTokens, status, error, latencyMs);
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