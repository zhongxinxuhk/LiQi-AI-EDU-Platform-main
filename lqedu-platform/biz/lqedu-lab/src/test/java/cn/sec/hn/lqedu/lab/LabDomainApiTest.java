package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.LqeduLabApplication;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * lqedu-lab 实验教学域最小闭环测试：模板 → 评测用例 → 启动实验（调度器对接）→ 提交 → 自动评测 → 成绩。
 */
@SpringBootTest(classes = {LqeduLabApplication.class, LabDomainApiTest.StubSchedulerConfig.class}, properties = {
        "spring.datasource.url=jdbc:h2:mem:lab_domain;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
class LabDomainApiTest {

    @TestConfiguration
    static class StubSchedulerConfig {
        static final Map<UUID, LabSchedulerClient.SubmittedJob> JOBS = new ConcurrentHashMap<>();

        @Bean
        @Primary
        LabSchedulerClient stubLabSchedulerClient() {
            return new LabSchedulerClient() {
                @Override
                public SubmittedJob submitJob(UUID userId, String labCode, String imageId,
                                              int cpuCores, int memoryMb, int gpuCount, int priority) {
                    UUID jobId = UUID.randomUUID();
                    SubmittedJob job = new SubmittedJob(jobId, "QUEUED", null, null, null, null);
                    JOBS.put(jobId, job);
                    return job;
                }

                @Override
                public Optional<SubmittedJob> fetchJob(UUID jobId) {
                    return Optional.ofNullable(JOBS.get(jobId));
                }
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    @DisplayName("预置实验模板可读，新增模板/用例并完整跑通启动→同步工作区→提交→自动评测→成绩")
    void fullLabTemplateStartSubmitEvaluateAndGradeLoop() throws Exception {
        // 1. 预置 2 套 Demo 模板开箱即用
        mockMvc.perform(get("/api/labs/templates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)));

        // 2. 创建新实验模板与 2 条评测用例
        MvcResult tplRes = mockMvc.perform(post("/api/labs/templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"lab-cnn-mnist","title":"CNN 手写数字识别实验","courseCode":"AI-301",
                                 "imageId":"jupyter/base-notebook:latest","cpuCores":2,"memoryMb":2048,"gpuCount":1}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("lab-cnn-mnist"))
                .andReturn();
        String templateId = json.readTree(tplRes.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/labs/templates/{id}/cases", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"构建 Conv2d 网络\",\"expectedKeyword\":\"Conv2d\",\"weight\":50,\"sortOrder\":1}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/labs/templates/{id}/cases", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"计算交叉熵损失\",\"expectedKeyword\":\"CrossEntropyLoss\",\"weight\":50,\"sortOrder\":2}"))
                .andExpect(status().isCreated());

        // 3. 学生启动实验（异步提交调度器返回 202 + jobId）
        UUID studentId = UUID.randomUUID();
        MvcResult startRes = mockMvc.perform(post("/api/labs/templates/{id}/start", templateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + studentId + "\",\"priority\":70}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.job.status").value("QUEUED"))
                .andExpect(jsonPath("$.submission.status").value("IN_PROGRESS"))
                .andReturn();
        JsonNode startJson = json.readTree(startRes.getResponse().getContentAsString());
        String submissionId = startJson.path("submission").path("id").asText();
        UUID jobId = UUID.fromString(startJson.path("job").path("id").asText());

        // 4. 模拟计算面完成供给并回调调度器 RUNNING，学生侧 syncJob=true 获取真实工作区地址
        StubSchedulerConfig.JOBS.put(jobId, new LabSchedulerClient.SubmittedJob(
                jobId, "RUNNING", "node-01", "pool-teaching", "sim-cnn-01",
                "/api/workspaces/" + jobId + "/proxy/jupyter/lab"));
        mockMvc.perform(get("/api/labs/submissions/{id}?syncJob=true", submissionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobStatus").value("RUNNING"))
                .andExpect(jsonPath("$.workspaceUrl").value("/api/workspaces/" + jobId + "/proxy/jupyter/lab"));

        // 5. 学生提交代码并触发自动评测（两条用例全中 → 100/100）
        mockMvc.perform(post("/api/labs/submissions/{id}/submit", submissionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"codeContent":"import torch.nn as nn\\nconv = nn.Conv2d(1, 16, 3)\\nloss_fn = nn.CrossEntropyLoss()",
                                 "reportSummary":"完成 MNIST CNN 训练，测试准确率 98.6%"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mockMvc.perform(post("/api/labs/submissions/{id}/evaluate", submissionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(100))
                .andExpect(jsonPath("$.maxScore").value(100))
                .andExpect(jsonPath("$.submission.status").value("GRADED"))
                .andExpect(jsonPath("$.cases.length()").value(2));

        // 6. 教师人工复核打分与成绩汇总查询
        mockMvc.perform(put("/api/labs/submissions/{id}/grade", submissionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":95,\"evaluator\":\"prof-li\",\"feedback\":\"代码结构清晰，建议补充混淆矩阵分析\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(95));

        MvcResult gradesRes = mockMvc.perform(get("/api/labs/grades?userId=" + studentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].score").value(95))
                .andReturn();
        assertThat(gradesRes.getResponse().getContentAsString()).contains("prof-li");
    }
}
