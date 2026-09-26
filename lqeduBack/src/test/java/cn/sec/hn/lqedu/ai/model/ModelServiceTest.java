package cn.sec.hn.lqedu.ai.model;

import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelServiceTest {

    @Mock
    private ModelRepository repository;

    @InjectMocks
    private ModelService service;

    private final UUID studentId = UUID.randomUUID();
    private final UUID providerId = UUID.randomUUID();
    private final UUID modelId = UUID.randomUUID();
    private final UUID templateId = UUID.randomUUID();

    @Test
    void chat_usesDefaultModelAndLogsAudit() {
        AiModelRecord model = new AiModelRecord(modelId, providerId, "OpenAI", "gpt-mock", "Mock GPT", 8192, true);
        when(repository.listEnabledModels()).thenReturn(List.of(model));

        ChatResponse response = service.chat(
                studentId, new ChatRequest(null, "什么是机器学习？", null, null));

        assertThat(response.reply()).contains("Mock GPT");
        assertThat(response.inputTokens()).isGreaterThan(0);
        verify(repository).insertCallLog(eq(studentId), eq(providerId), eq(modelId), any(), anyInt(), anyInt(),
                eq("SUCCEEDED"), eq(null), anyInt());
    }

    @Test
    void chat_noModels_throwsServiceUnavailable() {
        when(repository.listEnabledModels()).thenReturn(List.of());

        assertThatThrownBy(() -> service.chat(studentId, new ChatRequest(null, "问题", null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        verify(repository, never()).insertCallLog(any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), anyInt());
    }

    @Test
    void chat_templateRendersVariables() {
        AiModelRecord model = new AiModelRecord(modelId, providerId, "OpenAI", "gpt-mock", "Mock GPT", 8192, true);
        when(repository.listEnabledModels()).thenReturn(List.of(model));
        when(repository.findPromptTemplateById(templateId)).thenReturn(Optional.of(
                new PromptTemplateRecord(templateId, "T1", "翻译", "翻译：{text}", "ACTIVE", null, null, null)));

        ChatResponse response = service.chat(studentId, new ChatRequest(
                null, null, templateId, Map.of("text", "hello")));

        assertThat(response.reply()).contains("翻译：hello");
    }

    @Test
    void chat_inactiveTemplate_throwsNotFound() {
        AiModelRecord model = new AiModelRecord(modelId, providerId, "OpenAI", "gpt-mock", "Mock GPT", 8192, true);
        when(repository.listEnabledModels()).thenReturn(List.of(model));
        when(repository.findPromptTemplateById(templateId)).thenReturn(Optional.of(
                new PromptTemplateRecord(templateId, "T1", "翻译", "翻译：{text}", "ARCHIVED", null, null, null)));

        assertThatThrownBy(() -> service.chat(
                studentId, new ChatRequest(null, null, templateId, null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void createPromptTemplate_requiresContent() {
        assertThatThrownBy(() -> service.createPromptTemplate(
                new PromptTemplateUpsertRequest(null, "模板", "  "), studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void chat_missingPromptAndTemplate_throwsBadRequest() {
        assertThatThrownBy(() -> service.chat(studentId, new ChatRequest(null, null, null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}