package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import cn.sec.hn.lqedu.workspace.WorkspaceController;
import cn.sec.hn.lqedu.workspace.WorkspaceProxyService;
import cn.sec.hn.lqedu.workspace.WorkspaceService;
import cn.sec.hn.lqedu.workspace.WorkspaceSessionResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WorkspaceController 行为契约 [TD-6.4 / ACR-25/26]。
 */
class WorkspaceControllerContractTest {

    private WorkspaceService workspaceService;
    private WorkspaceProxyService proxyService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        workspaceService = mock(WorkspaceService.class);
        proxyService = mock(WorkspaceProxyService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new WorkspaceController(workspaceService, proxyService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("启动工作区：200 且返回会话与 Jupyter 工具")
    void startWorkspaceReturnsSession() throws Exception {
        UUID sessionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(workspaceService.startWorkspace(any())).thenReturn(new WorkspaceSessionResponse(
                sessionId, userId, "lab-jupyter-01", "RUNNING",
                OffsetDateTime.parse("2026-12-01T10:00:00Z"), List.of()));

        mockMvc.perform(post("/api/workspaces/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + userId + "\",\"labId\":\"lab-jupyter-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId.toString()))
                .andExpect(jsonPath("$.labId").value("lab-jupyter-01"))
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test
    @DisplayName("代理访问：原样返回上游状态与流式正文")
    void proxyForwardsUpstreamResponse() throws Exception {
        UUID sessionId = UUID.randomUUID();
        when(proxyService.forward(eq(sessionId), eq("jupyter"), any())).thenReturn(
                ResponseEntity.ok()
                        .header("X-LQEDU-Workspace-Status", "PROXIED")
                        .body((StreamingResponseBody) output ->
                                output.write("proxied".getBytes(StandardCharsets.UTF_8)))
        );

        mockMvc.perform(get("/api/workspaces/{sessionId}/proxy/{tool}/lab/tree", sessionId, "jupyter"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-LQEDU-Workspace-Status", "PROXIED"))
                .andExpect(content().string("proxied"));
    }

    @Test
    @DisplayName("代理访问：会话不存在时 404")
    void proxyWithUnknownSessionReturns404() throws Exception {
        UUID sessionId = UUID.randomUUID();
        when(proxyService.forward(eq(sessionId), eq("jupyter"), any()))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "实验工作区不存在或已过期。"));

        mockMvc.perform(get("/api/workspaces/{sessionId}/proxy/{tool}/lab", sessionId, "jupyter"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("实验工作区不存在或已过期。"));
    }

    @Test
    @DisplayName("手动销毁：幂等返回 204")
    void destroyWorkspaceIsIdempotent() throws Exception {
        UUID sessionId = UUID.randomUUID();

        mockMvc.perform(delete("/api/workspaces/{sessionId}", sessionId))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/workspaces/{sessionId}", sessionId))
                .andExpect(status().isNoContent());

        verify(workspaceService, times(2)).destroyWorkspace(sessionId);
    }
}
