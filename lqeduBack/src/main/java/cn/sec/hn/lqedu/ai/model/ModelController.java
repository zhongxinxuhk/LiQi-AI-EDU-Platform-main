package cn.sec.hn.lqedu.ai.model;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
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

    @PostMapping("/students/{studentId}/ai/chat")
    public ChatResponse chat(@PathVariable UUID studentId, @RequestBody ChatRequest request) {
        return service.chat(studentId, request);
    }
}