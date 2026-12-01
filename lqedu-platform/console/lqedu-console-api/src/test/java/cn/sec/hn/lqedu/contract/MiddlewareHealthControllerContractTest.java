package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.controller.MiddlewareHealthController;
import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareComponentHealth;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthResponse;
import cn.sec.hn.lqedu.infrastructure.middleware.MiddlewareHealthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MiddlewareHealthController 行为契约基线 [TD-5.7 / ACR 基线]。
 *
 * <p>关键契约：任一中间件 DOWN 时端点返回 503 而非 200，供探活与告警区分。
 */
class MiddlewareHealthControllerContractTest {

    private MiddlewareHealthService middlewareHealthService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        middlewareHealthService = mock(MiddlewareHealthService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new MiddlewareHealthController(middlewareHealthService))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("全部中间件在线：200 且 status=UP")
    void allUpReturns200() throws Exception {
        when(middlewareHealthService.checkAll()).thenReturn(MiddlewareHealthResponse.of(List.of(
                MiddlewareComponentHealth.up("postgres", 3, "PostgreSQL 16.6"),
                MiddlewareComponentHealth.up("redis", 1, "Redis 7.4"))));

        mockMvc.perform(get("/api/system/middleware/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.length()").value(2))
                .andExpect(jsonPath("$.components[0].status").value("UP"));
    }

    @Test
    @DisplayName("任一中间件离线：503 且 status=DOWN")
    void anyDownReturns503() throws Exception {
        when(middlewareHealthService.checkAll()).thenReturn(MiddlewareHealthResponse.of(List.of(
                MiddlewareComponentHealth.up("postgres", 3, "PostgreSQL 16.6"),
                MiddlewareComponentHealth.down("redis", 5, new IllegalStateException("connection refused")))));

        mockMvc.perform(get("/api/system/middleware/health"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.components[1].status").value("DOWN"))
                .andExpect(jsonPath("$.components[1].error").value("connection refused"));
    }

    @Test
    @DisplayName("探活本身抛异常：500 且不泄露堆栈")
    void probeFailureReturns500() throws Exception {
        when(middlewareHealthService.checkAll()).thenThrow(new IllegalStateException("pool exhausted"));

        mockMvc.perform(get("/api/system/middleware/health"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("服务异常，请稍后重试。"));
    }
}