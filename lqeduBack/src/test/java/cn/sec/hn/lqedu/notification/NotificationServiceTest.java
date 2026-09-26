package cn.sec.hn.lqedu.notification;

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
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository repository;

    @Mock
    private CourseRepository courseRepository;

    @InjectMocks
    private NotificationService service;

    private final UUID studentId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID courseId = UUID.randomUUID();
    private final UUID classId = UUID.randomUUID();
    private final UUID notificationId = UUID.randomUUID();

    @Test
    void sendNotification_teacherForeignCourse_throwsForbidden() {
        NotificationSendRequest request = new NotificationSendRequest(
                "SYSTEM", "通知", "内容", null, null, null, List.of(courseId));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);
        when(repository.resolveRecipients(null, null, List.of(courseId)))
                .thenReturn(Set.of(studentId));

        assertThatThrownBy(() -> service.sendNotification(teacherId, request, true))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void sendNotification_noRecipients_throwsBadRequest() {
        NotificationSendRequest request = new NotificationSendRequest(
                "SYSTEM", "通知", "内容", null, null, null, null);
        when(repository.resolveRecipients(null, null, null)).thenReturn(Set.of());

        assertThatThrownBy(() -> service.sendNotification(null, request, false))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).insert(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void sendNotification_classTarget_sendsToResolvedRecipients() {
        NotificationSendRequest request = new NotificationSendRequest(
                "SYSTEM", "通知", "内容", null, null, List.of(classId), null);
        when(repository.resolveRecipients(null, List.of(classId), null))
                .thenReturn(Set.of(studentId));

        int sent = service.sendNotification(teacherId, request, false);

        assertThat(sent).isEqualTo(1);
        verify(repository).insert(any(UUID.class), eq(studentId), eq(teacherId), eq("SYSTEM"),
                eq("通知"), eq("内容"), eq(null));
    }

    @Test
    void markRead_foreignRecipient_throwsForbidden() {
        when(repository.findById(notificationId)).thenReturn(Optional.of(notification(UUID.randomUUID())));

        assertThatThrownBy(() -> service.markRead(studentId, notificationId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void markRead_ownNotification_returnsRead() {
        NotificationRecord read = new NotificationRecord(notificationId, studentId, teacherId, "SYSTEM",
                "标题", "内容", null, OffsetDateTime.now(), OffsetDateTime.now());
        when(repository.findById(notificationId)).thenReturn(Optional.of(notification(studentId)));
        when(repository.markRead(notificationId, studentId)).thenReturn(Optional.of(read));

        NotificationResponse response = service.markRead(studentId, notificationId);

        assertThat(response.unread()).isFalse();
    }

    @Test
    void getForStudent_foreign_throwsForbidden() {
        when(repository.findById(notificationId)).thenReturn(Optional.of(notification(UUID.randomUUID())));

        assertThatThrownBy(() -> service.getForStudent(studentId, notificationId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private NotificationRecord notification(UUID recipientId) {
        return new NotificationRecord(notificationId, recipientId, teacherId, "SYSTEM",
                "标题", "内容", null, null, OffsetDateTime.now());
    }
}