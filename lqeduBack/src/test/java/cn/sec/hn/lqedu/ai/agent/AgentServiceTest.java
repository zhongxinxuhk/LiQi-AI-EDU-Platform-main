package cn.sec.hn.lqedu.ai.agent;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentServiceTest {

    @Mock
    private AgentRepository repository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseCurriculumRepository curriculumRepository;

    @InjectMocks
    private AgentService service;

    private final UUID studentId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID flowId = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();

    private AgentFlowRecord flow(String status, UUID courseId, UUID createdBy) {
        return new AgentFlowRecord(flowId, "分析流程", null,
                "{\"nodes\":[\"检索\",\"推理\",\"汇总\"]}", status, courseId, createdBy, 0);
    }

    @Test
    void run_publishedFlow_returnsMockTrace() {
        when(repository.findFlowById(flowId)).thenReturn(Optional.of(flow("PUBLISHED", null, teacherId)));
        when(repository.createRun(any(UUID.class), eq(flowId), eq(studentId), eq("输入")))
                .thenAnswer(invocation -> new AgentRunResponse(
                        invocation.getArgument(0), flowId, "分析流程", studentId, "输入",
                        "RUNNING", null, null, OffsetDateTime.now(), null, OffsetDateTime.now()));
        when(repository.finishRun(any(UUID.class), eq("SUCCEEDED"), any(), eq(null)))
                .thenReturn(new AgentRunResponse(runId, flowId, "分析流程", studentId, "输入",
                        "SUCCEEDED", "轨迹", null, OffsetDateTime.now(), OffsetDateTime.now(), OffsetDateTime.now()));

        AgentRunResponse response = service.run(studentId, new AgentRunInput(flowId, "输入"));

        assertThat(response.status()).isEqualTo("SUCCEEDED");
        verify(repository).finishRun(any(UUID.class), eq("SUCCEEDED"), any(), eq(null));
    }

    @Test
    void run_unpublished_throwsBadRequest() {
        when(repository.findFlowById(flowId)).thenReturn(Optional.of(flow("DRAFT", null, teacherId)));

        assertThatThrownBy(() -> service.run(studentId, new AgentRunInput(flowId, "输入")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).createRun(any(), any(), any(), any());
    }

    @Test
    void run_courseFlowUnauthorized_throwsForbidden() {
        UUID courseId = UUID.randomUUID();
        when(repository.findFlowById(flowId)).thenReturn(Optional.of(flow("PUBLISHED", courseId, teacherId)));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(false);

        assertThatThrownBy(() -> service.run(studentId, new AgentRunInput(flowId, "输入")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void publishFlow_foreign_throwsForbidden() {
        when(repository.findFlowById(flowId)).thenReturn(Optional.of(flow("DRAFT", null, UUID.randomUUID())));

        assertThatThrownBy(() -> service.publishFlow(teacherId, flowId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void publishFlow_draft_returnsPublished() {
        when(repository.findFlowById(flowId)).thenReturn(Optional.of(flow("DRAFT", null, teacherId)));
        when(repository.updateFlowStatus(flowId, "PUBLISHED")).thenReturn(Optional.of(flow("PUBLISHED", null, teacherId)));

        AgentFlowRecord response = service.publishFlow(teacherId, flowId);

        assertThat(response.status()).isEqualTo("PUBLISHED");
    }

    @Test
    void listRunsForStudent_appliesBoundedLimit() {
        when(repository.listRunsByUser(studentId, 50)).thenReturn(List.of());

        assertThat(service.listRunsForStudent(studentId)).isEmpty();

        verify(repository).listRunsByUser(studentId, 50);
    }

    @Test
    void listForStudent_returnsRepositoryVisibleSet() {
        List<AgentFlowRecord> rows = List.of(
                flow("PUBLISHED", null, teacherId),
                flow("PUBLISHED", UUID.randomUUID(), teacherId));
        when(repository.listFlowsForStudent(studentId)).thenReturn(rows);

        List<AgentFlowRecord> visible = service.listForStudent(studentId);

        assertThat(visible).hasSize(2);
        verifyNoInteractions(curriculumRepository);
    }

    @Test
    void listForTeacher_returnsRepositoryVisibleSet() {
        List<AgentFlowRecord> rows = List.of(flow("DRAFT", null, teacherId));
        when(repository.listFlowsForTeacher(teacherId)).thenReturn(rows);

        assertThat(service.listForTeacher(teacherId)).containsExactlyElementsOf(rows);
        verifyNoInteractions(curriculumRepository);
    }
}