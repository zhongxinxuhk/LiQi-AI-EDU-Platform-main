package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class LabService {
    /** 镜像引用白名单：字母数字开头，仅 . _ : / @ -，≤255 字符（供后续容器平台直连使用的字符串）。 */
    private static final Pattern DOCKER_REF_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._:/@-]{0,254}$");

    /** 数据存储引用白名单：字母数字开头，仅 . _ / -，≤255 字符（对象存储 bucket / 前缀）。 */
    private static final Pattern BUCKET_REF_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._/-]{0,254}$");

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
        requireSafeDockerRef(request.dockerRef());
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
        requireSafeBucketRef(request.bucketRef());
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

    /**
     * 学生跨课程实验目录：只返回「已发布 ∩ 本人选课」的实验模板。
     *
     * @param type 实验类型过滤（coding / training / data，大小写不敏感；未知值返回 400）
     * @param q   关键词（匹配实验名称 / 课程名称 / 实验说明，大小写不敏感）
     */
    public List<StudentLabSummaryResponse> listStudentLabs(UUID studentId, String type, String q) {
        requireNotNull(studentId, "学生不能为空。");
        return repository.listStudentLabs(studentId, normalizeLabType(type), clean(q))
                .stream().map(this::toSummaryResponse).toList();
    }

    public StudentLabDetailResponse getStudentLab(UUID studentId, UUID labId) {
        requireNotNull(studentId, "学生不能为空。");
        requireNotNull(labId, "实验编号不能为空。");
        StudentLabRecord record = repository.findStudentLab(studentId, labId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验不存在或未对您开放。"));
        return toDetailResponse(record);
    }

    /**
     * 学生端实验的字段缺口声明 —— 由后端声明、前端原样呈现。
     *
     * <p>这些缺口是数据模型层面的：{@code edu_experiment_template} 目前只有
     * 名称/类型/课程/镜像/数据集/资源/说明，没有目标、步骤、资料、截止时间等字段，
     * 也没有「学生-实验」进度表。前端不得自行编造，也不得静默留空。
     */
    private static final List<String> STUDENT_LAB_NOT_INTEGRATED = List.of(
            "实验目标、步骤与资料：实验模板暂无对应字段，暂未接入。",
            "截止时间、完成进度与个人学习状态：平台暂无学生-实验进度数据，暂未接入。",
            "实验模块选择（JupyterLab / VS Code / 终端等）：实验模板暂无对应字段，暂未接入。");

    private static final List<String> STUDENT_LAB_TYPES = List.of("CODING", "TRAINING", "DATA");

    private static String normalizeLabType(String type) {
        String cleaned = clean(type);
        if (cleaned == null) {
            return null;
        }
        String normalized = cleaned.toUpperCase(Locale.ROOT);
        if (!STUDENT_LAB_TYPES.contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "无效的实验类型。");
        }
        return normalized;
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

    /** 镜像引用：拒绝 .. 与白名单外字符（空格 / 分号 / 引号等），避免下游拼命令或路径时被注入。 */
    private static void requireSafeDockerRef(String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        String value = raw.trim();
        if (!DOCKER_REF_PATTERN.matcher(value).matches() || value.contains("..")) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "镜像引用格式不正确（限 255 字符，仅字母 / 数字 / . _ : / @ -，且不得包含 ..）。");
        }
    }

    /** 数据集存储引用：同上，额外禁止 @（非存储路径字符）。 */
    private static void requireSafeBucketRef(String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        String value = raw.trim();
        if (!BUCKET_REF_PATTERN.matcher(value).matches() || value.contains("..")) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "数据集存储引用格式不正确（限 255 字符，仅字母 / 数字 / . _ / -，且不得包含 ..）。");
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

    private StudentLabSummaryResponse toSummaryResponse(StudentLabRecord record) {
        return new StudentLabSummaryResponse(
                record.id(), record.courseId(), record.courseName(), record.title(), record.type(),
                record.imageName(), record.datasetName(), record.cpuMilli(), record.memoryMb(),
                record.gpu(), record.instructions(), record.updatedAt());
    }

    private StudentLabDetailResponse toDetailResponse(StudentLabRecord record) {
        return new StudentLabDetailResponse(
                record.id(), record.courseId(), record.courseName(), record.title(), record.type(),
                record.imageName(), record.datasetName(), record.cpuMilli(), record.memoryMb(),
                record.gpu(), record.instructions(), record.updatedAt(), STUDENT_LAB_NOT_INTEGRATED);
    }
}
