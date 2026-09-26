package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class LabService {
    private final LabRepository repository;
    private final CourseRepository courseRepository;
    private final CourseCurriculumRepository curriculumRepository;

    public LabService(LabRepository repository,
                      CourseRepository courseRepository,
                      CourseCurriculumRepository curriculumRepository) {
        this.repository = repository;
        this.courseRepository = courseRepository;
        this.curriculumRepository = curriculumRepository;
    }

    /* ── 镜像 ── */

    public List<LabImageResponse> listImages() {
        return repository.listImages().stream().map(this::toResponse).toList();
    }

    public LabImageResponse createImage(LabImageUpsertRequest request, UUID operatorId) {
        requireName(request);
        return toResponse(repository.createImage(request, operatorId));
    }

    public LabImageResponse publishImage(UUID id) {
        requireImage(id);
        return toResponse(repository.updateImageStatus(id, "PUBLISHED")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "镜像不存在。")));
    }

    public LabImageResponse deprecateImage(UUID id) {
        requireImage(id);
        return toResponse(repository.updateImageStatus(id, "DEPRECATED")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "镜像不存在。")));
    }

    /* ── 数据集 ── */

    public List<DatasetResponse> listDatasets(UUID courseId) {
        return repository.listDatasets(courseId).stream().map(this::toResponse).toList();
    }

    public DatasetResponse createDataset(DatasetUpsertRequest request, UUID ownerId) {
        requireName(request);
        return toResponse(repository.createDataset(request, ownerId));
    }

    /* ── 实验模板 ── */

    public ExperimentTemplatePageResponse listTemplates(
            UUID courseId, String status, int page, int pageSize) {
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<ExperimentTemplateResponse> items = repository
                .listTemplates(courseId, clean(status), normalizedPageSize, offset)
                .stream().map(this::toResponse).toList();
        long total = repository.countTemplates(courseId, clean(status));
        return new ExperimentTemplatePageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    public ExperimentTemplateResponse createTemplate(
            ExperimentTemplateUpsertRequest request, UUID operatorId) {
        requireName(request);
        requireCourse(request.courseId());
        return toResponse(repository.createTemplate(request, operatorId));
    }

    public ExperimentTemplateResponse publishTemplate(UUID id) {
        requireTemplate(id);
        return toResponse(repository.updateTemplateStatus(id, "PUBLISHED")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验模板不存在。")));
    }

    public ExperimentTemplateResponse archiveTemplate(UUID id) {
        requireTemplate(id);
        return toResponse(repository.updateTemplateStatus(id, "ARCHIVED")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验模板不存在。")));
    }

    /* ── 教师维度 ── */

    public LabImageResponse teacherCreateImage(UUID teacherId, LabImageUpsertRequest request) {
        return createImage(request, teacherId);
    }

    public LabImageResponse teacherPublishImage(UUID teacherId, UUID imageId) {
        LabImageRecord image = requireImage(imageId);
        if (!teacherId.equals(image.createdBy())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能发布自己创建的镜像。");
        }
        return publishImage(imageId);
    }

    public LabImageResponse teacherDeprecateImage(UUID teacherId, UUID imageId) {
        LabImageRecord image = requireImage(imageId);
        if (!teacherId.equals(image.createdBy())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能废弃自己创建的镜像。");
        }
        return deprecateImage(imageId);
    }

    public DatasetResponse teacherCreateDataset(UUID teacherId, DatasetUpsertRequest request) {
        requireName(request);
        if (request.courseId() != null) {
            ensureTeacherOwnsCourse(request.courseId(), teacherId);
        }
        return createDataset(request, teacherId);
    }

    public ExperimentTemplatePageResponse teacherListTemplates(
            UUID teacherId, UUID courseId, String status, int page, int pageSize) {
        if (courseId != null) {
            ensureTeacherOwnsCourse(courseId, teacherId);
        }
        return listTemplates(courseId, status, page, pageSize);
    }

    public ExperimentTemplateResponse teacherCreateTemplate(
            UUID teacherId, ExperimentTemplateUpsertRequest request) {
        requireName(request);
        ensureTeacherOwnsCourse(request.courseId(), teacherId);
        return createTemplate(request, teacherId);
    }

    public ExperimentTemplateResponse teacherPublishTemplate(UUID teacherId, UUID templateId) {
        ExperimentTemplateRecord template = requireTemplate(templateId);
        ensureTeacherOwnsCourse(template.courseId(), teacherId);
        return publishTemplate(templateId);
    }

    public ExperimentTemplateResponse teacherArchiveTemplate(UUID teacherId, UUID templateId) {
        ExperimentTemplateRecord template = requireTemplate(templateId);
        ensureTeacherOwnsCourse(template.courseId(), teacherId);
        return archiveTemplate(templateId);
    }

    /* ── 学生维度 ── */

    public List<ExperimentTemplateResponse> listStudentExperiments(UUID studentId, UUID courseId) {
        requireNotNull(studentId, "学生不能为空。");
        requireCourse(courseId);
        if (!curriculumRepository.studentAuthorizedForCourse(studentId, courseId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "该课程未对您开放。");
        }
        return repository.listTemplates(courseId, "PUBLISHED", 100, 0)
                .stream().map(this::toResponse).toList();
    }

    /* ── 校验辅助 ── */

    private void ensureTeacherOwnsCourse(UUID courseId, UUID teacherId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师不能为空。");
        }
        requireCourse(courseId);
        if (!courseRepository.teacherOwnsCourse(courseId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能管理本人课程。");
        }
    }

    private LabImageRecord requireImage(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "镜像不能为空。");
        }
        return repository.findImageById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "镜像不存在。"));
    }

    private ExperimentTemplateRecord requireTemplate(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "实验模板不能为空。");
        }
        return repository.findTemplateById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验模板不存在。"));
    }

    private void requireCourse(UUID courseId) {
        if (courseId == null || courseRepository.findCourseById(courseId).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "课程不存在。");
        }
    }

    private static void requireName(LabImageUpsertRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "镜像名称不能为空。");
        }
    }

    private static void requireName(DatasetUpsertRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数据集名称不能为空。");
        }
    }

    private static void requireName(ExperimentTemplateUpsertRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "实验名称不能为空。");
        }
    }

    private static void requireNotNull(UUID value, String message) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private LabImageResponse toResponse(LabImageRecord record) {
        return new LabImageResponse(
                record.id(), record.name(), record.tag(), record.framework(), record.dockerRef(),
                record.description(), record.status(), record.createdBy(), record.createdAt(), record.updatedAt());
    }

    private DatasetResponse toResponse(DatasetRecord record) {
        return new DatasetResponse(
                record.id(), record.name(), record.scope(), record.courseId(), record.version(),
                record.bucketRef(), record.description(), record.ownerId(), record.status(),
                record.createdAt(), record.updatedAt());
    }

    private ExperimentTemplateResponse toResponse(ExperimentTemplateRecord record) {
        return new ExperimentTemplateResponse(
                record.id(), record.courseId(), record.chapterId(), record.title(), record.type(),
                record.imageId(), record.imageName(), record.datasetId(), record.datasetName(),
                record.cpuMilli(), record.memoryMb(), record.gpu(), record.instructions(),
                record.status(), record.createdBy(), record.createdAt(), record.updatedAt());
    }
}