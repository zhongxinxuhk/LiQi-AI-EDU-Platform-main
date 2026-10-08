package cn.sec.hn.lqedu.course;

import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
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
class CourseServiceTest {

    @Mock
    private CourseRepository repository;

    @InjectMocks
    private CourseService service;

    private final UUID courseId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID classId = UUID.randomUUID();

    @Test
    void createCourse_withRelations_bindsTeachersAndClasses() {
        CourseUpsertRequest request = new CourseUpsertRequest(
                null, "AI101", "深度学习", "课程描述",
                List.of(teacherId), List.of(classId));
        CourseRecord created = sampleRecord(courseId, "AI101", "深度学习", "ACTIVE");
        when(repository.createCourse(any(), any())).thenReturn(created);
        when(repository.findCourseById(courseId)).thenReturn(Optional.of(created));
        when(repository.listTeachersByCourse(courseId)).thenReturn(List.of());
        when(repository.listClassesByCourse(courseId)).thenReturn(List.of());

        CourseResponse response = service.createCourse(request, UUID.randomUUID());

        assertThat(response.name()).isEqualTo("深度学习");
        verify(repository).addCourseTeachers(courseId, List.of(teacherId));
        verify(repository).addCourseClasses(courseId, List.of(classId));
    }

    @Test
    void createCourse_blankName_throwsBadRequest() {
        CourseUpsertRequest request = new CourseUpsertRequest(null, null, "  ", null, null, null);

        assertThatThrownBy(() -> service.createCourse(request, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void createCourse_duplicateCode_throwsConflict() {
        CourseUpsertRequest request = new CourseUpsertRequest(null, "AI101", "深度学习", null, null, null);
        when(repository.createCourse(any(), any())).thenThrow(new DuplicateKeyException("dup"));

        assertThatThrownBy(() -> service.createCourse(request, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void archiveCourse_missing_throwsNotFound() {
        when(repository.updateCourseStatus(courseId, "ARCHIVED")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.archiveCourse(courseId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void getTeacherCourse_foreignCourse_throwsForbidden() {
        when(repository.findCourseById(courseId)).thenReturn(Optional.of(sampleRecord(courseId, "AI101", "深度学习", "ACTIVE")));
        when(repository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.getTeacherCourse(teacherId, courseId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void addClassToTeacherCourse_ownCourse_succeeds() {
        CourseClassUpdateRequest request = new CourseClassUpdateRequest(teacherId, List.of(classId));
        CourseRecord record = sampleRecord(courseId, "AI101", "深度学习", "ACTIVE");
        when(repository.findCourseById(courseId)).thenReturn(Optional.of(record));
        when(repository.teacherOwnsCourse(courseId, teacherId)).thenReturn(true);
        when(repository.listTeachersByCourse(courseId)).thenReturn(List.of());
        when(repository.listClassesByCourse(courseId)).thenReturn(List.of());

        CourseResponse response = service.addClassToTeacherCourse(teacherId, courseId, request);

        assertThat(response.id()).isEqualTo(courseId);
        verify(repository).addCourseClasses(courseId, List.of(classId));
    }

    @Test
    void addTeachers_foreignCourseAdmin_requiresExistingCourse() {
        CourseTeacherUpdateRequest request = new CourseTeacherUpdateRequest(null, List.of(teacherId));
        when(repository.findCourseById(courseId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addTeachers(courseId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verify(repository, never()).addCourseTeachers(any(), any());
    }

    @Test
    void listTeacherCourses_appliesBoundedLimit() {
        when(repository.listCoursesByTeacher(teacherId, 100)).thenReturn(List.of());

        assertThat(service.listTeacherCourses(teacherId)).isEmpty();

        verify(repository).listCoursesByTeacher(teacherId, 100);
        verify(repository, never()).listCoursesByTeacher(teacherId);
    }

    @Test
    void listCoursesByClass_appliesBoundedLimit() {
        when(repository.listCoursesByClass(classId, 100)).thenReturn(List.of());

        assertThat(service.listCoursesByClass(classId)).isEmpty();

        verify(repository).listCoursesByClass(classId, 100);
    }

    @Test
    void listStudentCourses_missingStudent_throwsBadRequest() {
        assertThatThrownBy(() -> service.listStudentCourses(null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void listStudentCourses_filtersToAuthorizedCoursesOnly() {
        CourseRecord authorized = sampleRecord(courseId, "AI101", "深度学习", "ACTIVE");
        when(repository.listCoursesForStudent(studentId, 100)).thenReturn(List.of(authorized));
        when(repository.listTeachersByCourseIds(List.of(courseId))).thenReturn(List.of(
                new CourseTeacherRecord(courseId, teacherId, "王老师", "主讲", "ACTIVE")));
        when(repository.listClassesByCourseIds(List.of(courseId))).thenReturn(List.of());

        List<CourseResponse> responses = service.listStudentCourses(studentId);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).teachers()).hasSize(1);
        assertThat(responses.get(0).teachers().get(0).name()).isEqualTo("王老师");
        verify(repository).listTeachersByCourseIds(List.of(courseId));
        verify(repository).listClassesByCourseIds(List.of(courseId));
    }

    @Test
    void listStudentCourses_noCourses_skipsRelationQueries() {
        when(repository.listCoursesForStudent(studentId, 100)).thenReturn(List.of());

        assertThat(service.listStudentCourses(studentId)).isEmpty();

        verify(repository, never()).listTeachersByCourseIds(any());
        verify(repository, never()).listClassesByCourseIds(any());
    }

    @Test
    void addTeachers_duplicateIds_deduplicates() {
        CourseTeacherUpdateRequest request = new CourseTeacherUpdateRequest(null, List.of(teacherId, teacherId));
        CourseRecord record = sampleRecord(courseId, "AI101", "深度学习", "ACTIVE");
        when(repository.findCourseById(courseId)).thenReturn(Optional.of(record));
        when(repository.listTeachersByCourse(courseId)).thenReturn(List.of());
        when(repository.listClassesByCourse(courseId)).thenReturn(List.of());

        service.addTeachers(courseId, request);

        verify(repository).addCourseTeachers(eq(courseId), eq(List.of(teacherId)));
    }

    private CourseRecord sampleRecord(UUID id, String code, String name, String status) {
        return new CourseRecord(id, null, code, name, "描述", status, null,
                OffsetDateTime.now(), OffsetDateTime.now(), 1, 1, 30);
    }
}