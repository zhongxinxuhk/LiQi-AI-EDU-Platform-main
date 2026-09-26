package cn.sec.hn.lqedu.course;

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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseCurriculumServiceTest {

    @Mock
    private CourseCurriculumRepository repository;

    @Mock
    private CourseRepository courseRepository;

    @InjectMocks
    private CourseCurriculumService service;

    private final UUID courseId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID chapterId = UUID.randomUUID();
    private final UUID childChapterId = UUID.randomUUID();
    private final UUID resourceId = UUID.randomUUID();

    @Test
    void getChapterTree_buildsNestedTree() {
        CourseChapterRecord parent = chapter(courseId, chapterId, null, "第 1 章", 1);
        CourseChapterRecord child = chapter(courseId, childChapterId, chapterId, "1.1 节", 1);
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(repository.listChapters(courseId)).thenReturn(List.of(parent, child));

        List<CourseChapterResponse> tree = service.getChapterTree(courseId);

        assertThat(tree).hasSize(1);
        assertThat(tree.get(0).children()).hasSize(1);
        assertThat(tree.get(0).children().get(0).title()).isEqualTo("1.1 节");
    }

    @Test
    void createChapter_foreignParent_throwsBadRequest() {
        UUID foreignParentId = UUID.randomUUID();
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(repository.findChapterById(foreignParentId))
                .thenReturn(Optional.of(chapter(UUID.randomUUID(), foreignParentId, null, "他课章节", 1)));

        CourseChapterUpsertRequest request = new CourseChapterUpsertRequest(foreignParentId, "新章节", null, 1);

        assertThatThrownBy(() -> service.createChapter(courseId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void archiveChapter_withActiveChildren_throwsBadRequest() {
        when(repository.findChapterById(chapterId)).thenReturn(Optional.of(chapter(courseId, chapterId, null, "章节", 1)));
        when(repository.hasActiveChildChapters(chapterId)).thenReturn(true);

        assertThatThrownBy(() -> service.archiveChapter(chapterId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).updateChapterStatus(any(), any());
    }

    @Test
    void createResource_newVersion_incrementsVersion() {
        CourseResourceUpsertRequest request = new CourseResourceUpsertRequest(
                resourceId, "课件 v2", "SLIDES", "a.pptx", "application/vnd.ms-powerpoint", 2048L, null);
        when(repository.findChapterById(chapterId)).thenReturn(Optional.of(chapter(courseId, chapterId, null, "章节", 1)));
        when(repository.createResource(eq(chapterId), eq(courseId), any(), any()))
                .thenReturn(new CourseResourceRecord(
                        resourceId, resourceId, courseId, chapterId, "课件 v2", "SLIDES",
                        "a.pptx", "application/vnd.ms-powerpoint", 2048L, null,
                        2, true, "ACTIVE", teacherId, OffsetDateTime.now()));

        CourseResourceResponse response = service.createResource(chapterId, request, teacherId);

        assertThat(response.version()).isEqualTo(2);
    }

    @Test
    void teacherCreateResource_foreignChapter_throwsForbidden() {
        CourseChapterRecord chapter = chapter(courseId, chapterId, null, "章节", 1);
        when(repository.findChapterById(chapterId)).thenReturn(Optional.of(chapter));
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        CourseResourceUpsertRequest request = new CourseResourceUpsertRequest(null, "课件", "DOC", null, null, null, null);

        assertThatThrownBy(() -> service.teacherCreateResource(teacherId, chapterId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void getStudentCurriculum_unauthorized_throwsForbidden() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(repository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(false);

        assertThatThrownBy(() -> service.getStudentCurriculum(studentId, courseId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void getStudentCurriculum_authorized_returnsTreeWithResources() {
        CourseChapterRecord chapter = chapter(courseId, chapterId, null, "第 1 章", 1);
        CourseResourceRecord resource = new CourseResourceRecord(
                resourceId, resourceId, courseId, chapterId, "课件", "DOC",
                "a.pdf", "application/pdf", 1024L, "minio://mock", 1, true, "ACTIVE", teacherId, OffsetDateTime.now());
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(repository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(true);
        when(repository.listChapters(courseId)).thenReturn(List.of(chapter));
        when(repository.listResources(chapterId, null, null, 100, 0)).thenReturn(List.of(resource));

        List<CourseChapterResponse> tree = service.getStudentCurriculum(studentId, courseId);

        assertThat(tree).hasSize(1);
        assertThat(tree.get(0).resources()).hasSize(1);
        assertThat(tree.get(0).resources().get(0).title()).isEqualTo("课件");
    }

    @Test
    void createChapter_missingCourse_throwsNotFound() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.empty());

        CourseChapterUpsertRequest request = new CourseChapterUpsertRequest(null, "新章节", null, 1);

        assertThatThrownBy(() -> service.createChapter(courseId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private CourseChapterRecord chapter(UUID courseId, UUID id, UUID parentId, String title, int sort) {
        return new CourseChapterRecord(id, courseId, parentId, title, null, sort, "ACTIVE", 0, 0);
    }

    private CourseRecord course() {
        return new CourseRecord(courseId, null, "AI101", "深度学习", null, "ACTIVE", null,
                OffsetDateTime.now(), OffsetDateTime.now(), 1, 1, 30);
    }
}