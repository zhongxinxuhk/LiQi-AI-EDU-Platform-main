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
import static org.mockito.Mockito.never;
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
    void createImage_unsafeDockerRef_throwsBadRequest() {
        LabImageUpsertRequest request = new LabImageUpsertRequest(
                "基础镜像", "1.0", "Python", "python:3.11; rm -rf /", "描述");

        assertThatThrownBy(() -> service.createImage(request, teacherId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).createImage(any(), any());
    }

    @Test
    void createImage_safeDockerRef_passesValidation() {
        LabImageUpsertRequest request = new LabImageUpsertRequest(
                "基础镜像", "1.0", "Python", "registry.example.com/lqedu/python:3.11-slim", "描述");
        when(repository.createImage(any(), any())).thenReturn(image(teacherId, imageId, "DRAFT"));

        assertThat(service.createImage(request, teacherId).status()).isEqualTo("DRAFT");
    }

    @Test
    void createDataset_unsafeBucketRef_throwsBadRequest() {
        DatasetUpsertRequest request = new DatasetUpsertRequest(
                "数据集", "PUBLIC", null, "s3://bucket/../../etc/passwd", "描述");

        assertThatThrownBy(() -> service.createDataset(request, teacherId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).createDataset(any(), any());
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

    /* ── 学生跨课程实验目录（第 6 期） ── */

    private StudentLabRecord studentLab() {
        return new StudentLabRecord(templateId, courseId, "深度学习", "线性回归实验", "CODING",
                "python-ml", "energy.csv", 2000, 4096, 1, "梯度下降实验", OffsetDateTime.now());
    }

    @Test
    void listStudentLabs_normalizesTypeAndKeyword() {
        when(repository.listStudentLabs(studentId, "CODING", "回归")).thenReturn(List.of(studentLab()));

        List<StudentLabSummaryResponse> responses = service.listStudentLabs(studentId, "coding", "  回归  ");

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).courseName()).isEqualTo("深度学习");
        assertThat(responses.get(0).imageName()).isEqualTo("python-ml");
        assertThat(responses.get(0).gpu()).isEqualTo(1);
    }

    @Test
    void listStudentLabs_unknownType_throwsBadRequest() {
        assertThatThrownBy(() -> service.listStudentLabs(studentId, "HACK", null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void getStudentLab_notVisible_throwsNotFound() {
        when(repository.findStudentLab(studentId, templateId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getStudentLab(studentId, templateId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void getStudentLab_carriesBackendDeclaredGaps() {
        when(repository.findStudentLab(studentId, templateId)).thenReturn(Optional.of(studentLab()));

        StudentLabDetailResponse response = service.getStudentLab(studentId, templateId);

        assertThat(response.title()).isEqualTo("线性回归实验");
        assertThat(response.notIntegrated()).isNotEmpty();
    }

    private LabImageRecord image(UUID createdBy, UUID id, String status) {
        return new LabImageRecord(id, "python-ml", "latest", "pytorch", "harbor://mock",
                null, status, createdBy, OffsetDateTime.now(), OffsetDateTime.now());
    }
}
