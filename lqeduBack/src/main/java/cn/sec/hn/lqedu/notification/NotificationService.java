package cn.sec.hn.lqedu.notification;

import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class NotificationService {
    private final NotificationRepository repository;
    private final CourseRepository courseRepository;

    public NotificationService(NotificationRepository repository, CourseRepository courseRepository) {
        this.repository = repository;
        this.courseRepository = courseRepository;
    }

    /** 由成绩首次发布事务写入，每份答卷对应一条仅发给考生的站内通知。 */
    public void notifyExamResult(UUID submissionId, UUID studentId, UUID examId, String examTitle) {
        repository.insert(submissionId, studentId, null, "GRADE", "考试成绩已发布",
                "《" + examTitle + "》的成绩已发布，进入考试详情可查看本人成绩。", "/student/exam/" + examId);
    }

    /**
     * 发送通知（管理员/教师）。
     * 教师向课程目标发送时校验课程归属；现阶段直写数据库，
     * RabbitMQ 异步通道接入后在此替换为 publish + 消费落库。
     */
    @Transactional
    public int sendNotification(UUID senderId, NotificationSendRequest request, boolean isTeacher) {
        requireTitle(request);
        String type = normalizeType(request.type());
        Set<UUID> recipients = repository.resolveRecipients(request.userIds(), request.classIds(), request.courseIds());
        if (isTeacher && request.courseIds() != null) {
            for (UUID courseId : request.courseIds()) {
                if (!courseRepository.teacherOwnsCourse(courseId, senderId)) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "教师只能向本人课程的学生发送通知。");
                }
            }
        }
        if (recipients.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "收件人不能为空。");
        }
        for (UUID recipientId : recipients) {
            repository.insert(UUID.randomUUID(), recipientId, senderId, type,
                    request.title().trim(), clean(request.content()), clean(request.link()));
        }
        return recipients.size();
    }

    public NotificationPageResponse listForStudent(UUID studentId, int page, int pageSize) {
        requireNotNull(studentId, "学生不能为空。");
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<NotificationResponse> items = repository
                .listByRecipient(studentId, normalizedPageSize, offset)
                .stream().map(this::toResponse).toList();
        long total = repository.countByRecipient(studentId);
        return new NotificationPageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    public long unreadCount(UUID studentId) {
        return repository.countUnread(studentId);
    }

    public NotificationResponse getForStudent(UUID studentId, UUID notificationId) {
        NotificationRecord record = requireNotification(notificationId);
        if (!record.recipientId().equals(studentId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无权查看该通知。");
        }
        return toResponse(record);
    }

    public NotificationResponse markRead(UUID studentId, UUID notificationId) {
        NotificationRecord record = requireNotification(notificationId);
        if (!record.recipientId().equals(studentId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无权操作该通知。");
        }
        return toResponse(repository.markRead(notificationId, studentId).orElse(record));
    }

    public long markAllRead(UUID studentId) {
        return repository.markAllRead(studentId);
    }

    /* ── 校验辅助 ── */

    private NotificationRecord requireNotification(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "通知不能为空。");
        }
        return repository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "通知不存在。"));
    }

    private static void requireTitle(NotificationSendRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "通知标题不能为空。");
        }
    }

    private static String normalizeType(String value) {
        if (value == null || value.isBlank()) {
            return "SYSTEM";
        }
        return value.trim();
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

    private NotificationResponse toResponse(NotificationRecord record) {
        return new NotificationResponse(
                record.id(), record.recipientId(), record.senderId(), record.type(),
                record.title(), record.content(), record.link(), record.readAt(), record.createdAt(),
                record.readAt() == null);
    }
}
