package cn.sec.hn.lqedu.academic;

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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeacherClassServiceTest {

    @Mock
    private AcademicRepository repository;

    @InjectMocks
    private AcademicService service;

    private final UUID teacherId = UUID.randomUUID();
    private final UUID otherTeacherId = UUID.randomUUID();
    private final UUID classId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();

    @Test
    void getTeacherClass_foreignClass_throwsForbidden() {
        when(repository.findClassById(classId)).thenReturn(Optional.of(sampleClass()));
        when(repository.teacherOwnsClass(classId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.getTeacherClass(teacherId, classId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void getTeacherClass_ownClass_returnsClass() {
        when(repository.findClassById(classId)).thenReturn(Optional.of(sampleClass()));
        when(repository.teacherOwnsClass(classId, teacherId)).thenReturn(true);

        ClassResponse response = service.getTeacherClass(teacherId, classId);

        assertThat(response.id()).isEqualTo(classId);
        assertThat(response.name()).isEqualTo("AI2101班");
    }

    @Test
    void listTeacherClassStudents_returnsPageAndStats() {
        ClassStudentRecord item = new ClassStudentRecord(
                studentId, "stu001", "张三", "430000", "13800000000",
                "ACTIVE", "ACTIVE", null);
        ClassStudentStats stats = new ClassStudentStats(1, 0, 1, 0, 0);
        when(repository.findClassById(classId)).thenReturn(Optional.of(sampleClass()));
        when(repository.teacherOwnsClass(classId, teacherId)).thenReturn(true);
        when(repository.listClassStudents(classId, null, null, 20, 0)).thenReturn(List.of(item));
        when(repository.countClassStudents(classId, null, null)).thenReturn(1L);
        when(repository.classStudentStats(classId)).thenReturn(stats);

        ClassStudentPageResponse response = service.listTeacherClassStudents(teacherId, classId, null, null, 1, 20);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).username()).isEqualTo("stu001");
        assertThat(response.total()).isEqualTo(1);
        assertThat(response.stats().memberCount()).isEqualTo(1);
        assertThat(response.stats().neverLoggedIn()).isZero();
    }

    @Test
    void inviteStudentsToTeacherClass_foreignClass_throwsForbidden() {
        when(repository.findClassById(classId)).thenReturn(Optional.of(sampleClass()));
        when(repository.teacherOwnsClass(classId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.inviteStudentsToTeacherClass(
                teacherId, classId, new ClassMembersUpdateRequest(List.of(studentId), otherTeacherId)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(repository, never()).inviteStudents(any(), any(), any());
    }

    @Test
    void inviteStudentsToTeacherClass_ownClass_forcesTeacherAsOperator() {
        when(repository.findClassById(classId)).thenReturn(Optional.of(sampleClass()));
        when(repository.teacherOwnsClass(classId, teacherId)).thenReturn(true);

        service.inviteStudentsToTeacherClass(
                teacherId, classId, new ClassMembersUpdateRequest(List.of(studentId), otherTeacherId));

        verify(repository).inviteStudents(eq(classId), eq(List.of(studentId)), eq(teacherId));
    }

    @Test
    void removeStudentFromTeacherClass_foreignClass_throwsForbidden() {
        when(repository.findClassById(classId)).thenReturn(Optional.of(sampleClass()));
        when(repository.teacherOwnsClass(classId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.removeStudentFromTeacherClass(teacherId, classId, studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(repository, never()).removeStudent(any(), any());
    }

    @Test
    void teacherScopedMethods_missingTeacherId_throwsBadRequest() {
        assertThatThrownBy(() -> service.getTeacherClass(null, classId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private ClassRecord sampleClass() {
        return new ClassRecord(classId, null, null, null, "AI2101", "AI2101班",
                "TEACHING", 2026, "JOIN123", true, "TEACHER_APPROVAL", "ACTIVE",
                10, 1, 1);
    }
}