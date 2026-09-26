package cn.sec.hn.lqedu.ai.model;

import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ModelService {
    private final ModelRepository repository;

    public ModelService(ModelRepository repository) {
        this.repository = repository;
    }

    /* ── 管理（预留，前端后续接入） ── */

    public List<ModelProviderRecord> listProviders() {
        return repository.listProviders();
    }

    public ModelProviderRecord createProvider(ModelProviderUpsertRequest request) {
        requireText(request.code(), "提供商编码不能为空。");
        requireText(request.name(), "提供商名称不能为空。");
        return repository.createProvider(request);
    }

    /** 启用/停用模型提供商。 */
    public ModelProviderRecord setProviderEnabled(UUID id, boolean enabled) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "提供商不能为空。");
        }
        if (repository.findProviderById(id).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "模型提供商不存在。");
        }
        return repository.updateProviderStatus(id, enabled)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "模型提供商不存在。"));
    }

    public List<AiModelRecord> listModels() {
        return repository.listModels();
    }

    public AiModelRecord createModel(AiModelUpsertRequest request) {
        requireText(request.code(), "模型编码不能为空。");
        requireText(request.name(), "模型名称不能为空。");
        if (request.providerId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "所属提供商不能为空。");
        }
        return repository.createModel(request);
    }

    public List<PromptTemplateRecord> listPromptTemplates() {
        return repository.listPromptTemplates();
    }

    public PromptTemplateRecord createPromptTemplate(PromptTemplateUpsertRequest request, UUID createdBy) {
        requireText(request.title(), "模板名称不能为空。");
        requireText(request.template(), "模板内容不能为空。");
        return repository.createPromptTemplate(request, createdBy);
    }

    /** 归档提示词模板（归档后学生端不可见，教师可重新启用）。 */
    public PromptTemplateRecord archivePromptTemplate(UUID id) {
        return repository.updatePromptTemplateStatus(requireTemplateId(id), "ARCHIVED")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "提示词模板不存在。"));
    }

    public PromptTemplateRecord activatePromptTemplate(UUID id) {
        return repository.updatePromptTemplateStatus(requireTemplateId(id), "ACTIVE")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "提示词模板不存在。"));
    }

    private UUID requireTemplateId(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "模板不能为空。");
        }
        if (repository.findPromptTemplateById(id).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "提示词模板不存在。");
        }
        return id;
    }

    /* ── 调用审计 ── */

    /** 分页查询调用审计；userId 非空时只返回该用户的调用记录。 */
    public CallLogPageResponse listCallLogs(UUID userId, UUID modelId, int page, int pageSize) {
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<CallLogResponse> items = repository
                .listCallLogs(userId, modelId, normalizedPageSize, offset)
                .stream()
                .map(row -> new CallLogResponse(
                        row.id(), row.userName(), row.modelName(), row.providerName(), row.prompt(),
                        row.inputTokens(), row.outputTokens(), row.status(), row.error(),
                        row.latencyMs(), row.createdAt()))
                .toList();
        long total = repository.countCallLogs(userId, modelId);
        long[] tokens = repository.sumTokens(userId, modelId);
        return new CallLogPageResponse(items, total, normalizedPage, normalizedPageSize, tokens[0], tokens[1]);
    }

    /* ── 学生模型调用（Mock） ── */

    /**
     * Mock 模型调用：真实环境接入 OpenAI 兼容 Provider 后替换为 HTTP 调用，
     * 此处按确定性规则回显，并写入调用审计（Token 用量按长度估算）。
     */
    public ChatResponse chat(UUID studentId, ChatRequest request) {
        requireNotNull(studentId, "学生不能为空。");
        if (request == null || (request.prompt() == null && request.templateId() == null)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "问题内容不能为空。");
        }
        AiModelRecord model = resolveModel(request.modelId());
        String prompt = renderPrompt(request);
        if (prompt == null || prompt.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "问题内容不能为空。");
        }
        long started = System.currentTimeMillis();
        int inputTokens = estimateTokens(prompt);
        String reply = mockReply(prompt, model);
        int outputTokens = estimateTokens(reply);
        int latencyMs = (int) (System.currentTimeMillis() - started);
        repository.insertCallLog(studentId, model.providerId(), model.id(), prompt,
                inputTokens, outputTokens, "SUCCEEDED", null, latencyMs);
        return new ChatResponse(reply, model.code(), inputTokens, outputTokens);
    }

    private AiModelRecord resolveModel(UUID modelId) {
        if (modelId != null) {
            return repository.listEnabledModels().stream()
                    .filter(model -> model.id().equals(modelId))
                    .findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "模型不存在或未启用。"));
        }
        return repository.listEnabledModels().stream().findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "暂无可用模型，请先配置。"));
    }

    private String renderPrompt(ChatRequest request) {
        if (request.templateId() != null) {
            PromptTemplateRecord template = repository.findPromptTemplateById(request.templateId())
                    .filter(t -> "ACTIVE".equals(t.status()))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "提示词模板不存在。"));
            return interpolate(template.template(), request.variables());
        }
        return request.prompt() == null ? "" : request.prompt().trim();
    }

    private String interpolate(String template, Map<String, String> variables) {
        String result = template;
        if (variables != null) {
            for (Map.Entry<String, String> entry : variables.entrySet()) {
                result = result.replace("{" + entry.getKey() + "}", entry.getValue() == null ? "" : entry.getValue());
            }
        }
        return result;
    }

    private String mockReply(String prompt, AiModelRecord model) {
        String brief = prompt.length() > 100 ? prompt.substring(0, 100) + "…" : prompt;
        return "（Mock 模型 " + model.name() + "）已收到您的问题：「" + brief
                + "」。当前为接口预留模式，接入 OpenAI 兼容模型服务后将返回真实推理结果。";
    }

    private static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 4.0));
    }

    private static void requireNotNull(UUID value, String message) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private static void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }
}