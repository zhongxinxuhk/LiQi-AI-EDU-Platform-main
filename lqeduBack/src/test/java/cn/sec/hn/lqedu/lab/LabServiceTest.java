package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRecord;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LabServiceTest {

    @Mock
    private LabRepository repository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseCurriculumRepository curriculumRepository;

    @InjectMocks
    private LabService service;

    private final UUID courseId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID imageId = UUID.randomUUID();
    private final UUID templateId = UUID.randomUUID();

    private CourseRecord course() {
        return new CourseRecord(courseId, null, "AI101", "深度学习", null, "ACTIVE", null,
                OffsetDateTime.now(), OffsetDateTime.now(), 1, 1, 30);
    }

    @Test
    void teacherPublishImage_notOwner_throwsForbidden() {
        when(repository.findImageById(imageId)).thenReturn(Optional.of(image(UUID.randomUUID(), imageId, "DRAFT")));

        assertThatThrownBy(() -> service.teacherPublishImage(teacherId, imageId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void teacherPublishImage_ownerPublishes() {
        when(repository.findImageById(imageId)).thenReturn(Optional.of(image(teacherId, imageId, "DRAFT")));
        when(repository.updateImageStatus(imageId, "PUBLISHED"))
                .thenReturn(Optional.of(image(teacherId, imageId, "PUBLISHED")));

        LabImageResponse response = service.teacherPublishImage(teacherId, imageId);

        assertThat(response.status()).isEqualTo("PUBLISHED");
    }

    @Test
    void teacherCreateTemplate_foreignCourse_throwsForbidden() {
        ExperimentTemplateUpsertRequest request = new ExperimentTemplateUpsertRequest(
                courseId, null, "实验", "CODING", null, null, 1000, 2048, 0, null);
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.teacherCreateTemplate(teacherId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void teacherCreateDataset_courseScopedWithoutOwnership_throwsForbidden() {
        DatasetUpsertRequest request = new DatasetUpsertRequest("数据集", "COURSE", courseId, null, null);
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.teacherCreateDataset(teacherId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void listStudentExperiments_unauthorized_throwsForbidden() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(false);

        assertThatThrownBy(() -> service.listStudentExperiments(studentId, courseId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void listStudentExperiments_returnsPublishedOnly() {
        ExperimentTemplateRecord template = new ExperimentTemplateRecord(
                templateId, courseId, null, "线性回归", "CODING", imageId, "python-ml",
                null, null, 1000, 2048, 0, null, "PUBLISHED", teacherId,
                OffsetDateTime.now(), OffsetDateTime.now());
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(true);
        when(repository.listTemplates(courseId, "PUBLISHED", 100, 0)).thenReturn(List.of(template));

        List<ExperimentTemplateResponse> responses = service.listStudentExperiments(studentId, courseId);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).imageName()).isEqualTo("python-ml");
    }

    @Test
    void createTemplate_missingCourse_throwsNotFound() {
        ExperimentTemplateUpsertRequest request = new ExperimentTemplateUpsertRequest(
                courseId, null, "实验", "CODING", null, null, null, null, null, null);
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createTemplate(request, teacherId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void createDataset_requiresName() {
        DatasetUpsertRequest request = new DatasetUpsertRequest("  ", "PUBLIC", null, null, null);

        assertThatThrownBy(() -> service.createDataset(request, teacherId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, org.mockito.Mockito.never()).createDataset(any(), any());
    }

    private LabImageRecord image(UUID createdBy, UUID id, String status) {
        return new LabImageRecord(id, "python-ml", "latest", "pytorch", "harbor://mock",
                null, status, createdBy, OffsetDateTime.now(), OffsetDateTime.now());
    }
}