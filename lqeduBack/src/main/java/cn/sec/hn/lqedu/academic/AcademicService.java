package cn.sec.hn.lqedu.academic;

import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

@Service
public class AcademicService {
    private final AcademicRepository repository;

    public AcademicService(AcademicRepository repository) {
        this.repository = repository;
    }

    public ClassPageResponse listClasses(String query, String status, int page, int pageSize) {
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<ClassResponse> items = repository.listClasses(clean(query), clean(status), normalizedPageSize, offset).stream()
                .map(this::toResponse)
                .toList();
        long total = repository.countClasses(clean(query), clean(status));
        return new ClassPageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    public List<ClassResponse> listTeacherClasses(UUID teacherId) {
        return repository.listClassesByTeacher(teacherId).stream()
                .map(this::toResponse)
                .toList();
    }

    public List<StudentSearchResponse> searchStudents(String query, UUID classId, int limit) {
        return repository.searchStudents(clean(query), classId, limit);
    }

    public ClassResponse getClass(UUID id) {
        return repository.findClassById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "班级不存在。"));
    }

    public ClassResponse createClass(ClassUpsertRequest request) {
        requireName(request.name());
        try {
            return toResponse(repository.createClass(request));
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "班级编码已存在。");
        }
    }

    public ClassResponse updateClass(UUID id, ClassUpsertRequest request) {
        requireName(request.name());
        try {
            return repository.updateClass(id, request)
                    .map(this::toResponse)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "班级不存在。"));
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "班级编码已存在。");
        }
    }

    public ClassResponse archiveClass(UUID id) {
        return repository.updateClassStatus(id, "ARCHIVED")
                .map(this::toResponse)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "班级不存在。"));
    }

    @Transactional
    public ClassResponse inviteStudents(UUID classId, ClassMembersUpdateRequest request) {
        getClass(classId);
        ensureTeacherOwnsClassIfPresent(classId, request.operatorId());
        repository.inviteStudents(classId, normalizeUserIds(request.userIds()), request.operatorId());
        return getClass(classId);
    }

    public ClassResponse removeStudent(UUID classId, UUID userId) {
        getClass(classId);
        repository.removeStudent(classId, userId);
        return getClass(classId);
    }

    @Transactional
    public ClassResponse addTeachers(UUID classId, ClassMembersUpdateRequest request) {
        getClass(classId);
        repository.addTeachers(classId, normalizeUserIds(request.userIds()));
        return getClass(classId);
    }

    public ClassResponse removeTeacher(UUID classId, UUID userId) {
        getClass(classId);
        repository.removeTeacher(classId, userId);
        return getClass(classId);
    }

    public ClassMembershipResponse joinClassByCode(ClassJoinRequest request) {
        if (request.studentId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "学生不能为空。");
        }
        String joinCode = requireText(request.joinCode(), "班级编号不能为空。");
        ClassRecord targetClass = repository.findClassByJoinCode(joinCode)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "班级编号不存在。"));
        if (!"ACTIVE".equals(targetClass.status())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "班级已不可加入。");
        }
        if (!Boolean.TRUE.equals(targetClass.joinEnabled())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "该班级未开放编号加入。");
        }
        String status = "DIRECT".equals(targetClass.joinMode()) ? "ACTIVE" : "JOIN_PENDING_TEACHER";
        String source = "DIRECT".equals(targetClass.joinMode()) ? "JOIN_CODE_DIRECT" : "JOIN_CODE_REVIEW";
        return toMembershipResponse(repository.requestJoinByCode(
                targetClass.id(),
                request.studentId(),
                status,
                source,
                request.requestMessage()
        ));
    }

    public ClassMembershipResponse acceptInvitation(UUID classId, UUID studentId, ClassMembershipActionRequest request) {
        getClass(classId);
        UUID actor = request.operatorId() == null ? studentId : request.operatorId();
        if (!studentId.equals(actor)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "只能由学生本人确认班级邀请。");
        }
        return toMembershipResponse(repository.acceptInvitation(classId, studentId, request.responseMessage()));
    }

    public ClassMembershipResponse rejectInvitation(UUID classId, UUID studentId, ClassMembershipActionRequest request) {
        getClass(classId);
        UUID actor = request.operatorId() == null ? studentId : request.operatorId();
        if (!studentId.equals(actor)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "只能由学生本人拒绝班级邀请。");
        }
        return toMembershipResponse(repository.rejectInvitation(classId, studentId, request.responseMessage()));
    }

    public ClassMembershipResponse approveJoinRequest(UUID classId, UUID studentId, ClassMembershipActionRequest request) {
        getClass(classId);
        if (request.operatorId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "审核教师不能为空。");
        }
        ensureTeacherOwnsClassIfPresent(classId, request.operatorId());
        return toMembershipResponse(repository.approveJoinRequest(classId, studentId, request.operatorId(), request.responseMessage()));
    }

    public ClassMembershipResponse rejectJoinRequest(UUID classId, UUID studentId, ClassMembershipActionRequest request) {
        getClass(classId);
        if (request.operatorId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "审核教师不能为空。");
        }
        ensureTeacherOwnsClassIfPresent(classId, request.operatorId());
        return toMembershipResponse(repository.rejectJoinRequest(classId, studentId, request.operatorId(), request.responseMessage()));
    }

    public ClassResponse getTeacherClass(UUID teacherId, UUID classId) {
        requireTeacherId(teacherId);
        ClassResponse result = getClass(classId);
        if (!repository.teacherOwnsClass(classId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能访问自己负责的班级。");
        }
        return result;
    }

    public ClassStudentPageResponse listTeacherClassStudents(
            UUID teacherId, UUID classId, String query, String memberStatus, int page, int pageSize) {
        getTeacherClass(teacherId, classId);
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<ClassStudentRecord> items = repository.listClassStudents(
                classId, clean(query), clean(memberStatus), normalizedPageSize, offset);
        long total = repository.countClassStudents(classId, clean(query), clean(memberStatus));
        return new ClassStudentPageResponse(
                items, total, normalizedPage, normalizedPageSize, repository.classStudentStats(classId));
    }

    @Transactional
    public ClassResponse inviteStudentsToTeacherClass(
            UUID teacherId, UUID classId, ClassMembersUpdateRequest request) {
        getTeacherClass(teacherId, classId);
        return inviteStudents(classId, new ClassMembersUpdateRequest(
                normalizeUserIds(request.userIds()), teacherId));
    }

    public ClassResponse removeStudentFromTeacherClass(UUID teacherId, UUID classId, UUID studentId) {
        getTeacherClass(teacherId, classId);
        repository.removeStudent(classId, studentId);
        return getClass(classId);
    }

    private void requireTeacherId(UUID teacherId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师不能为空。");
        }
    }

    private void ensureTeacherOwnsClassIfPresent(UUID classId, UUID teacherId) {
        if (teacherId != null && !repository.teacherOwnsClass(classId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能操作自己负责的班级。");
        }
    }

    private List<UUID> normalizeUserIds(List<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户列表不能为空。");
        }
        LinkedHashSet<UUID> normalized = new LinkedHashSet<>();
        for (UUID userId : userIds) {
            if (userId != null) {
                normalized.add(userId);
            }
        }
        if (normalized.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户列表不能为空。");
        }
        return List.copyOf(normalized);
    }

    private ClassResponse toResponse(ClassRecord record) {
        return new ClassResponse(
                record.id(),
                record.schoolId(),
                record.departmentId(),
                record.majorId(),
                record.code(),
                record.name(),
                record.classType(),
                record.gradeYear(),
                record.joinCode(),
                record.joinEnabled(),
                record.joinMode(),
                record.status(),
                record.studentCount(),
                record.pendingStudentCount(),
                record.teacherCount()
        );
    }

    private ClassMembershipResponse toMembershipResponse(ClassMembershipRecord record) {
        return new ClassMembershipResponse(
                record.classId(),
                record.studentId(),
                record.status(),
                record.source()
        );
    }

    private static String requireName(String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "班级名称不能为空。");
        }
        return value.trim();
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return value.trim();
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
