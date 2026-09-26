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
import static org.mockito.ArgumentMatchers.anyBoolean;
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

    @Test
    void listCallLogs_returnsAggregatedTokens() {
        when(repository.listCallLogs(studentId, null, 20, 0)).thenReturn(List.of(
                new ModelRepository.CallLogRow(UUID.randomUUID(), "张三", "Mock GPT", "OpenAI",
                        "什么是机器学习", 12, 30, "SUCCEEDED", null, 5, java.time.OffsetDateTime.now())));
        when(repository.countCallLogs(studentId, null)).thenReturn(1L);
        when(repository.sumTokens(studentId, null)).thenReturn(new long[]{12, 30});

        CallLogPageResponse response = service.listCallLogs(studentId, null, 1, 20);

        assertThat(response.total()).isEqualTo(1);
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).userName()).isEqualTo("张三");
        assertThat(response.inputTokens()).isEqualTo(12);
        assertThat(response.outputTokens()).isEqualTo(30);
    }

    @Test
    void listCallLogs_clampsPageSize() {
        when(repository.listCallLogs(null, null, 100, 0)).thenReturn(List.of());
        when(repository.countCallLogs(null, null)).thenReturn(0L);
        when(repository.sumTokens(null, null)).thenReturn(new long[]{0, 0});

        CallLogPageResponse response = service.listCallLogs(null, null, 0, 500);

        assertThat(response.page()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(100);
    }

    @Test
    void archivePromptTemplate_missing_throwsNotFound() {
        when(repository.findPromptTemplateById(templateId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.archivePromptTemplate(templateId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void archivePromptTemplate_existing_setsArchived() {
        when(repository.findPromptTemplateById(templateId)).thenReturn(Optional.of(
                new PromptTemplateRecord(templateId, "T1", "翻译", "翻译：{text}", "ACTIVE", null, null, null)));
        when(repository.updatePromptTemplateStatus(templateId, "ARCHIVED")).thenReturn(Optional.of(
                new PromptTemplateRecord(templateId, "T1", "翻译", "翻译：{text}", "ARCHIVED", null, null, null)));

        PromptTemplateRecord response = service.archivePromptTemplate(templateId);

        assertThat(response.status()).isEqualTo("ARCHIVED");
    }

    @Test
    void setProviderEnabled_existing_setsEnabled() {
        when(repository.findProviderById(providerId)).thenReturn(Optional.of(
                new ModelProviderRecord(providerId, "openai", "OpenAI", null, null, false)));
        when(repository.updateProviderStatus(providerId, true)).thenReturn(Optional.of(
                new ModelProviderRecord(providerId, "openai", "OpenAI", null, null, true)));

        ModelProviderRecord response = service.setProviderEnabled(providerId, true);

        assertThat(response.enabled()).isTrue();
        verify(repository).updateProviderStatus(providerId, true);
    }

    @Test
    void setProviderEnabled_disable_setsDisabled() {
        when(repository.findProviderById(providerId)).thenReturn(Optional.of(
                new ModelProviderRecord(providerId, "openai", "OpenAI", null, null, true)));
        when(repository.updateProviderStatus(providerId, false)).thenReturn(Optional.of(
                new ModelProviderRecord(providerId, "openai", "OpenAI", null, null, false)));

        assertThat(service.setProviderEnabled(providerId, false).enabled()).isFalse();
    }

    @Test
    void setProviderEnabled_missing_throwsNotFound() {
        when(repository.findProviderById(providerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.setProviderEnabled(providerId, true))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verify(repository, never()).updateProviderStatus(eq(providerId), anyBoolean());
    }
}