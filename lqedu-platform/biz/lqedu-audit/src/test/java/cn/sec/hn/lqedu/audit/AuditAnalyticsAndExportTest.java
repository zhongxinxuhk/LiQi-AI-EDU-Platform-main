package cn.sec.hn.lqedu.audit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuditAnalyticsAndExportTest {

    @Test
    @DisplayName("审计统计汇总与防 CSV 公式注入导出")
    void statsAndFormulaSafeCsvExport() throws Exception {
        AuditLogRepository repo = mock(AuditLogRepository.class);
        UUID u1 = UUID.randomUUID();
        AuditLogRecord okOp = new AuditLogRecord(
                UUID.randomUUID(), AuditEventType.OPERATION, u1, "admin", "管理员", "admin",
                "创建课程", "AI-301", "POST", "/api/admin/academic/courses", 200, true,
                "127.0.0.1", "JUnit", "正常操作", OffsetDateTime.now()
        );
        AuditLogRecord failLogin = new AuditLogRecord(
                UUID.randomUUID(), AuditEventType.LOGIN, null, null, null, "attacker",
                "=CMD|' /C calc'!A0", "admin", "POST", "/api/auth/password-login", 401, false,
                "10.0.0.8", "curl", "+malicious", OffsetDateTime.now()
        );

        when(repo.list(any(), any(), any(), anyInt(), anyInt())).thenReturn(List.of(okOp, failLogin));
        when(repo.count(any(), any(), any())).thenReturn(2L);

        AuditLogService service = new AuditLogService(repo);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AuditController(service)).build();

        mockMvc.perform(get("/api/admin/audit/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(2))
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.failureCount").value(1))
                .andExpect(jsonPath("$.loginFailureCount").value(1));

        mockMvc.perform(get("/api/admin/audit/logs/export"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"'=CMD|' /C calc'!A0\"")))
                .andExpect(content().string(containsString("\"'+malicious\"")));

        assertEquals("\"'=SUM(A1:A2)\"", AuditLogService.csvCell("=SUM(A1:A2)"));
    }
}
