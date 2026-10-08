package cn.sec.hn.lqedu.ai.rag;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    @Mock
    private RagRepository repository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseCurriculumRepository curriculumRepository;

    @InjectMocks
    private RagService service;

    private final UUID studentId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID courseId = UUID.randomUUID();
    private final UUID kbId = UUID.randomUUID();
    private final UUID otherOwner = UUID.randomUUID();

    @Test
    void splitChunks_splitsByFixedSize() {
        String content = "a".repeat(900);
        List<String> chunks = RagService.splitChunks(content);
        assertThat(chunks).hasSize(3);
        assertThat(chunks.get(0)).hasSize(400);
        assertThat(chunks.get(2)).hasSize(100);
    }

    @Test
    void listForStudent_returnsRepositoryVisibleSet() {
        KnowledgeBaseRecord publicKb = kb("PUBLIC", null, otherOwner);
        KnowledgeBaseRecord courseKb = kb("COURSE", courseId, otherOwner);
        when(repository.listKnowledgeBasesForStudent(studentId)).thenReturn(List.of(publicKb, courseKb));

        List<KnowledgeBaseRecord> visible = service.listForStudent(studentId);

        assertThat(visible).hasSize(2);
        assertThat(visible).extracting(KnowledgeBaseRecord::scope).containsExactly("PUBLIC", "COURSE");
        verifyNoInteractions(curriculumRepository);
    }

    @Test
    void listForTeacher_returnsRepositoryVisibleSet() {
        KnowledgeBaseRecord own = kb("PERSONAL", null, teacherId);
        when(repository.listKnowledgeBasesForTeacher(teacherId)).thenReturn(List.of(own));

        List<KnowledgeBaseRecord> visible = service.listForTeacher(teacherId);

        assertThat(visible).containsExactly(own);
        verifyNoInteractions(curriculumRepository);
    }

    @Test
    void query_unauthorizedCourse_throwsForbidden() {
        when(repository.findKnowledgeBaseById(kbId))
                .thenReturn(Optional.of(kb("COURSE", courseId, otherOwner)));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(false);

        assertThatThrownBy(() -> service.query(studentId, kbId, new QueryRequest("问题", 3)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void query_public_returnsHitsAndAnswer() {
        when(repository.findKnowledgeBaseById(kbId)).thenReturn(Optional.of(kb("PUBLIC", null, otherOwner)));
        when(repository.searchChunks(eq(kbId), anyList(), eq(3)))
                .thenReturn(List.of(new RagHit("文档一", "机器学习是人工智能的分支。", 1)));

        RagQueryResponse response = service.query(studentId, kbId, new QueryRequest("什么是机器学习？", 3));

        assertThat(response.hits()).hasSize(1);
        assertThat(response.answer()).contains("机器学习是人工智能的分支");
    }

    @Test
    void addDocument_foreignKb_throwsForbidden() {
        when(repository.findKnowledgeBaseById(kbId)).thenReturn(Optional.of(kb("PERSONAL", null, otherOwner)));

        assertThatThrownBy(() -> service.addDocument(teacherId, kbId, new DocumentUpsertRequest("标题", "内容")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(repository, never()).addDocument(any(), any(), any(), any(), anyInt(), any());
    }

    @Test
    void createKnowledgeBase_courseNotOwned_throwsForbidden() {
        KnowledgeBaseUpsertRequest request = new KnowledgeBaseUpsertRequest("知识库", "COURSE", courseId);
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.createKnowledgeBase(teacherId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private KnowledgeBaseRecord kb(String scope, UUID courseId, UUID ownerId) {
        return new KnowledgeBaseRecord(kbId, "知识库", scope, courseId, ownerId, "ACTIVE", 0, 0);
    }
}