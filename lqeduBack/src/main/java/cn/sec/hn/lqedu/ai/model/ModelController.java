package cn.sec.hn.lqedu.ai.model;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import cn.sec.hn.lqedu.auth.RequireAuthenticated;
import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import cn.sec.hn.lqedu.auth.ActorUserId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    @RequireAnyRole("admin")
    public List<ModelProviderRecord> listProviders() {
        return service.listProviders();
    }

    @PostMapping("/ai-model-providers")
    @RequireAnyRole("admin")
    public ModelProviderRecord createProvider(@RequestBody ModelProviderUpsertRequest request) {
        return service.createProvider(request);
    }

    @PostMapping("/ai-model-providers/{id}/enable")
    @RequireAnyRole("admin")
    public ModelProviderRecord enableProvider(@PathVariable UUID id) {
        return service.setProviderEnabled(id, true);
    }

    @PostMapping("/ai-model-providers/{id}/disable")
    @RequireAnyRole("admin")
    public ModelProviderRecord disableProvider(@PathVariable UUID id) {
        return service.setProviderEnabled(id, false);
    }

    @GetMapping("/ai-models")
    @RequireAuthenticated
    public List<AiModelRecord> listModels() {
        return service.listModels();
    }

    @PostMapping("/ai-models")
    @RequireAnyRole("admin")
    public AiModelRecord createModel(@RequestBody AiModelUpsertRequest request) {
        return service.createModel(request);
    }

    @GetMapping("/ai-prompt-templates")
    @RequireAuthenticated
    public List<PromptTemplateRecord> listPromptTemplates() {
        return service.listPromptTemplates();
    }

    @PostMapping("/ai-prompt-templates")
    @RequireAnyRole("teacher")
    public PromptTemplateRecord createPromptTemplate(
            @RequestBody PromptTemplateUpsertRequest request,
            @ActorUserId UUID actorUserId
    ) {
        return service.createPromptTemplate(request, actorUserId);
    }

    @PostMapping("/ai-prompt-templates/{id}/archive")
    @RequireAnyRole("teacher")
    public PromptTemplateRecord archivePromptTemplate(@PathVariable UUID id) {
        return service.archivePromptTemplate(id);
    }

    @PostMapping("/ai-prompt-templates/{id}/activate")
    @RequireAnyRole("teacher")
    public PromptTemplateRecord activatePromptTemplate(@PathVariable UUID id) {
        return service.activatePromptTemplate(id);
    }

    /* ── 调用审计 ── */

    /** 管理员视角：全部调用记录。 */
    @GetMapping("/ai-call-logs")
    @RequireAnyRole("admin")
    public CallLogPageResponse listCallLogs(
            @RequestParam(required = false) UUID modelId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listCallLogs(null, modelId, page, pageSize);
    }

    /** 教师/学生视角：仅本人调用记录。 */
    @GetMapping("/users/{userId}/ai-call-logs")
    @RequireSelfOrAdmin("userId")
    public CallLogPageResponse listUserCallLogs(
            @PathVariable UUID userId,
            @RequestParam(required = false) UUID modelId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listCallLogs(userId, modelId, page, pageSize);
    }

    @PostMapping("/students/{studentId}/ai/chat")
    @RequireSelfOrAdmin("studentId")
    public ChatResponse chat(@PathVariable UUID studentId, @RequestBody ChatRequest request) {
        return service.chat(studentId, request);
    }
}
