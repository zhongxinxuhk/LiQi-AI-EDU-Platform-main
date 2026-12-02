package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.audit.AuditController;
import cn.sec.hn.lqedu.audit.AuditLogPageResponse;
import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AuditController 行为契约基线 [TD-7.1 / ACR 基线]。
 */
class AuditControllerContractTest {

    private AuditLogService auditLogService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        auditLogService = mock(AuditLogService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AuditController(auditLogService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("审计日志分页：200 且返回分页字段")
    void listLogsReturnsPage() throws Exception {
        when(auditLogService.list(any(), any(), any(), eq(1), eq(20)))
                .thenReturn(new AuditLogPageResponse(List.of(), 0L, 1, 20));

        mockMvc.perform(get("/api/admin/audit/logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.pageSize").value(20))
                .andExpect(jsonPath("$.items").isArray());
    }

    @Test
    @DisplayName("手工记录审计事件：204 且透传动作与目标")
    void recordEventReturns204() throws Exception {
        mockMvc.perform(post("/api/admin/audit/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"eventType":"LOGIN","action":"manual","target":"alice",
                                 "statusCode":200,"success":true,"detail":"imported"}
                                """))
                .andExpect(status().isNoContent());

        verify(auditLogService).recordManualEvent(
                any(), any(), any(), eq("manual"), eq("alice"), any(), any(), any(), any());
    }
}