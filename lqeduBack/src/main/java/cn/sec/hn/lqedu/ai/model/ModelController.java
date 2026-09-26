package cn.sec.hn.lqedu.ai.model;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class ModelController {
    private final ModelService service;

    public ModelController(ModelService service) {
        this.service = service;
    }

    @GetMapping("/ai-model-providers")
    public List<ModelProviderRecord> listProviders() {
        return service.listProviders();
    }

    @PostMapping("/ai-model-providers")
    public ModelProviderRecord createProvider(@RequestBody ModelProviderUpsertRequest request) {
        return service.createProvider(request);
    }

    @PostMapping("/ai-model-providers/{id}/enable")
    public ModelProviderRecord enableProvider(@PathVariable UUID id) {
        return service.setProviderEnabled(id, true);
    }

    @PostMapping("/ai-model-providers/{id}/disable")
    public ModelProviderRecord disableProvider(@PathVariable UUID id) {
        return service.setProviderEnabled(id, false);
    }

    @GetMapping("/ai-models")
    public List<AiModelRecord> listModels() {
        return service.listModels();
    }

    @PostMapping("/ai-models")
    public AiModelRecord createModel(@RequestBody AiModelUpsertRequest request) {
        return service.createModel(request);
    }

    @GetMapping("/ai-prompt-templates")
    public List<PromptTemplateRecord> listPromptTemplates() {
        return service.listPromptTemplates();
    }

    @PostMapping("/ai-prompt-templates")
    public PromptTemplateRecord createPromptTemplate(
            @RequestBody PromptTemplateUpsertRequest request,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        return service.createPromptTemplate(request, actorUserId);
    }

    @PostMapping("/ai-prompt-templates/{id}/archive")
    public PromptTemplateRecord archivePromptTemplate(@PathVariable UUID id) {
        return service.archivePromptTemplate(id);
    }

    @PostMapping("/ai-prompt-templates/{id}/activate")
    public PromptTemplateRecord activatePromptTemplate(@PathVariable UUID id) {
        return service.activatePromptTemplate(id);
    }

    /* ── 调用审计 ── */

    /** 管理员视角：全部调用记录。 */
    @GetMapping("/ai-call-logs")
    public CallLogPageResponse listCallLogs(
            @RequestParam(required = false) UUID modelId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listCallLogs(null, modelId, page, pageSize);
    }

    /** 教师/学生视角：仅本人调用记录。 */
    @GetMapping("/users/{userId}/ai-call-logs")
    public CallLogPageResponse listUserCallLogs(
            @PathVariable UUID userId,
            @RequestParam(required = false) UUID modelId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listCallLogs(userId, modelId, page, pageSize);
    }

    @PostMapping("/students/{studentId}/ai/chat")
    public ChatResponse chat(@PathVariable UUID studentId, @RequestBody ChatRequest request) {
        return service.chat(studentId, request);
    }
}