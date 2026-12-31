package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LabSandboxEvaluatorTest {

    @Test
    @DisplayName("真实 Python 沙箱判题：通过、断言失败与死循环超时强杀")
    void realPythonSandboxPassFailAndTimeout() {
        LabSandboxEvaluator evaluator = new LabSandboxEvaluator("SUBPROCESS", "docker", "python:3.12-alpine", "python3", 2L);

        String goodCode = "def add(a, b):\n    return a + b\n";
        LabSandboxEvaluator.ExecutionOutcome pass = evaluator.evaluateCase(goodCode, "exec:assert add(2, 3) == 5");
        assertTrue(pass.passed(), "Expected python assertion pass, output=" + pass.output());

        LabSandboxEvaluator.ExecutionOutcome fail = evaluator.evaluateCase(goodCode, "exec:assert add(2, 3) == 99");
        assertFalse(fail.passed());

        String infiniteLoop = "while True:\n    pass\n";
        LabSandboxEvaluator.ExecutionOutcome timeout = evaluator.evaluateCase(infiniteLoop, "exec:assert True");
        assertFalse(timeout.passed());
        assertTrue(timeout.output().contains("timeout"), "Expected timeout message, got: " + timeout.output());

        // 向后兼容关键字判题
        LabSandboxEvaluator.ExecutionOutcome kw = evaluator.evaluateCase(goodCode, "def add");
        assertTrue(kw.passed());
    }

    @Test
    @DisplayName("未加入对应课程班级的学生启动实训时返回 403 Forbidden")
    void startLabBlocksUnenrolledStudentWhenGuardEnforced() {
        LabRepository repo = mock(LabRepository.class);
        LabSchedulerClient scheduler = mock(LabSchedulerClient.class);
        LabAuditClient audit = mock(LabAuditClient.class);
        LabAcademicClient academic = mock(LabAcademicClient.class);

        UUID tplId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        when(repo.findTemplate(tplId)).thenReturn(Optional.of(new LabRepository.LabTemplate(
                tplId, "dl-01", "深度学习实验", "AI-301", "1.0", "desc", "img",
                2, 4096, 0, 90, "", true, Instant.now(), Instant.now()
        )));
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "未加入课程 AI-301 班级"))
                .when(academic).assertStudentCanAccessCourse(studentId, "AI-301");

        LabService service = new LabService(repo, scheduler, audit,
                new LabSandboxEvaluator("SUBPROCESS", "docker", "python:3.12-alpine", "python3", 5L),
                academic);

        ApiException ex = assertThrows(ApiException.class,
                () -> service.startLab(tplId, new LabService.StartLabRequest(studentId, null, 60)));
        assertEquals(HttpStatus.FORBIDDEN, ex.status());
    }
}
