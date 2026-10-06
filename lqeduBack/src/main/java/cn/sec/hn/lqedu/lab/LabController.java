package cn.sec.hn.lqedu.lab;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class LabController {
    private final LabService service;

    public LabController(LabService service) {
        this.service = service;
    }

    /* ── 管理员维度 ── */

    @GetMapping("/lab-images")
    public List<LabImageResponse> listImages() {
        return service.listImages();
    }

    @PostMapping("/lab-images")
    public LabImageResponse createImage(
            @RequestBody LabImageUpsertRequest request,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        return service.createImage(request, actorUserId);
    }

    @PostMapping("/lab-images/{id}/publish")
    public LabImageResponse publishImage(@PathVariable UUID id) {
        return service.publishImage(id);
    }

    @PostMapping("/lab-images/{id}/deprecate")
    public LabImageResponse deprecateImage(@PathVariable UUID id) {
        return service.deprecateImage(id);
    }

    @GetMapping("/datasets")
    public List<DatasetResponse> listDatasets(@RequestParam(required = false) UUID courseId) {
        return service.listDatasets(courseId);
    }

    @PostMapping("/datasets")
    public DatasetResponse createDataset(
            @RequestBody DatasetUpsertRequest request,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        return service.createDataset(request, actorUserId);
    }

    @GetMapping("/experiment-templates")
    public ExperimentTemplatePageResponse listTemplates(
            @RequestParam(required = false) UUID courseId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listTemplates(courseId, status, page, pageSize);
    }

    @PostMapping("/experiment-templates")
    public ExperimentTemplateResponse createTemplate(
            @RequestBody ExperimentTemplateUpsertRequest request,
            @RequestHeader(name = "X-LQEDU-Actor-User-Id", required = false) UUID actorUserId
    ) {
        return service.createTemplate(request, actorUserId);
    }

    @PostMapping("/experiment-templates/{id}/publish")
    public ExperimentTemplateResponse publishTemplate(@PathVariable UUID id) {
        return service.publishTemplate(id);
    }

    @PostMapping("/experiment-templates/{id}/archive")
    public ExperimentTemplateResponse archiveTemplate(@PathVariable UUID id) {
        return service.archiveTemplate(id);
    }

    /* ── 教师维度 ── */

    @PostMapping("/teachers/{teacherId}/lab-images")
    public LabImageResponse teacherCreateImage(
            @PathVariable UUID teacherId, @RequestBody LabImageUpsertRequest request) {
        return service.teacherCreateImage(teacherId, request);
    }

    @PostMapping("/teachers/{teacherId}/lab-images/{imageId}/publish")
    public LabImageResponse teacherPublishImage(
            @PathVariable UUID teacherId, @PathVariable UUID imageId) {
        return service.teacherPublishImage(teacherId, imageId);
    }

    @PostMapping("/teachers/{teacherId}/lab-images/{imageId}/deprecate")
    public LabImageResponse teacherDeprecateImage(
            @PathVariable UUID teacherId, @PathVariable UUID imageId) {
        return service.teacherDeprecateImage(teacherId, imageId);
    }

    @PostMapping("/teachers/{teacherId}/datasets")
    public DatasetResponse teacherCreateDataset(
            @PathVariable UUID teacherId, @RequestBody DatasetUpsertRequest request) {
        return service.teacherCreateDataset(teacherId, request);
    }

    @GetMapping("/teachers/{teacherId}/experiment-templates")
    public ExperimentTemplatePageResponse teacherListTemplates(
            @PathVariable UUID teacherId,
            @RequestParam(required = false) UUID courseId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.teacherListTemplates(teacherId, courseId, status, page, pageSize);
    }

    @PostMapping("/teachers/{teacherId}/experiment-templates")
    public ExperimentTemplateResponse teacherCreateTemplate(
            @PathVariable UUID teacherId, @RequestBody ExperimentTemplateUpsertRequest request) {
        return service.teacherCreateTemplate(teacherId, request);
    }

    @PostMapping("/teachers/{teacherId}/experiment-templates/{templateId}/publish")
    public ExperimentTemplateResponse teacherPublishTemplate(
            @PathVariable UUID teacherId, @PathVariable UUID templateId) {
        return service.teacherPublishTemplate(teacherId, templateId);
    }

    @PostMapping("/teachers/{teacherId}/experiment-templates/{templateId}/archive")
    public ExperimentTemplateResponse teacherArchiveTemplate(
            @PathVariable UUID teacherId, @PathVariable UUID templateId) {
        return service.teacherArchiveTemplate(teacherId, templateId);
    }

    /* ── 学生维度 ── */

    @GetMapping("/students/{studentId}/courses/{courseId}/experiments")
    public List<ExperimentTemplateResponse> listStudentExperiments(
            @PathVariable UUID studentId, @PathVariable UUID courseId) {
        return service.listStudentExperiments(studentId, courseId);
    }

    /** 学生跨课程实验目录（只含已发布 ∩ 本人选课）。 */
    @GetMapping("/students/{studentId}/labs")
    public List<StudentLabSummaryResponse> listStudentLabs(
            @PathVariable UUID studentId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String q) {
        return service.listStudentLabs(studentId, type, q);
    }

    @GetMapping("/students/{studentId}/labs/{labId}")
    public StudentLabDetailResponse getStudentLab(
            @PathVariable UUID studentId, @PathVariable UUID labId) {
        return service.getStudentLab(studentId, labId);
    }
}
