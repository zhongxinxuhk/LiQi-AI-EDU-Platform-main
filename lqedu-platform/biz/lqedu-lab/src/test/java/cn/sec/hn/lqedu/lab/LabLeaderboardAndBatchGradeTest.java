package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.common.error.ApiExceptionHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LabLeaderboardAndBatchGradeTest {

    @Test
    @DisplayName("实训排行榜去重取最高分并排序 + 教师批量批改结果汇总")
    void leaderboardAndBatchGradeWork() throws Exception {
        LabRepository repo = mock(LabRepository.class);
        LabSchedulerClient scheduler = mock(LabSchedulerClient.class);
        LabAuditClient audit = mock(LabAuditClient.class);

        UUID tplId = UUID.randomUUID();
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID sub1Low = UUID.randomUUID();
        UUID sub1High = UUID.randomUUID();
        UUID sub2 = UUID.randomUUID();

        LabRepository.LabTemplate tpl = new LabRepository.LabTemplate(
                tplId, "llm-01", "大模型微调实验", "AI-301", "1.0", "desc", "img:1",
                2, 4096, 1, 90, "# starter", true, Instant.now(), Instant.now()
        );
        when(repo.findTemplate(tplId)).thenReturn(Optional.of(tpl));

        LabRepository.LabSubmission s1Low = new LabRepository.LabSubmission(
                sub1Low, tplId, u1, null, null, "SUCCEEDED", null, "code", "rep", "GRADED",
                70, 100, "auto", "ok", Instant.now().minusSeconds(300), Instant.now().minusSeconds(200),
                Instant.now().minusSeconds(400), Instant.now()
        );
        LabRepository.LabSubmission s1High = new LabRepository.LabSubmission(
                sub1High, tplId, u1, null, null, "SUCCEEDED", null, "code", "rep", "GRADED",
                96, 100, "teacher", "great", Instant.now().minusSeconds(100), Instant.now().minusSeconds(50),
                Instant.now().minusSeconds(200), Instant.now()
        );
        LabRepository.LabSubmission s2 = new LabRepository.LabSubmission(
                sub2, tplId, u2, null, null, "SUCCEEDED", null, "code", "rep", "GRADED",
                88, 100, "teacher", "good", Instant.now().minusSeconds(150), Instant.now().minusSeconds(120),
                Instant.now().minusSeconds(250), Instant.now()
        );

        when(repo.listSubmissions(eq(null), eq(tplId), anyInt())).thenReturn(List.of(s1Low, s1High, s2));
        when(repo.findSubmission(sub1High)).thenReturn(Optional.of(s1High));
        when(repo.findSubmission(sub2)).thenReturn(Optional.of(s2));

        LabService service = new LabService(repo, scheduler, audit);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new LabController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        mockMvc.perform(get("/api/labs/templates/{id}/leaderboard", tplId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].rank").value(1))
                .andExpect(jsonPath("$[0].userId").value(u1.toString()))
                .andExpect(jsonPath("$[0].score").value(96))
                .andExpect(jsonPath("$[1].rank").value(2))
                .andExpect(jsonPath("$[1].score").value(88));

        mockMvc.perform(post("/api/labs/submissions/batch-grade")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "evaluator": "prof_zhang",
                                  "items": [
                                    {"submissionId": "%s", "score": 96, "feedback": "优秀"},
                                    {"submissionId": "%s", "score": 150, "feedback": "超范围分值"}
                                  ]
                                }
                                """.formatted(sub1High, sub2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.succeeded").value(1))
                .andExpect(jsonPath("$.failed").value(1));
    }
}
