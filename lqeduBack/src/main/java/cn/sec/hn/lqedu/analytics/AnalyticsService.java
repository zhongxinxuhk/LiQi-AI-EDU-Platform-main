package cn.sec.hn.lqedu.analytics;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRecord;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class AnalyticsService {
    private static final List<String> BAND_ORDER =
            List.of("未评分", "0-59", "60-69", "70-79", "80-89", "90-100");

    private final AnalyticsRepository repository;
    private final CourseRepository courseRepository;
    private final CourseCurriculumRepository curriculumRepository;

    public AnalyticsService(AnalyticsRepository repository,
                            CourseRepository courseRepository,
                            CourseCurriculumRepository curriculumRepository) {
        this.repository = repository;
        this.courseRepository = courseRepository;
        this.curriculumRepository = curriculumRepository;
    }

    public GradebookResponse gradebook(UUID teacherId, UUID courseId) {
        ensureTeacherOwnsCourse(teacherId, courseId);
        CourseRecord course = requireCourse(courseId);
        long totalAssignments = repository.countPublishedAssignments(courseId);
        List<GradebookRow> rows = new ArrayList<>();
        for (GradebookRow row : repository.listGradebook(courseId)) {
            long missing = Math.max(totalAssignments - row.submissionCount(), 0);
            rows.add(new GradebookRow(row.studentId(), row.studentName(), row.username(),
                    row.submissionCount(), row.gradedCount(), missing, row.averageScore(),
                    row.examGradedCount(), row.examAverageScore()));
        }
        return new GradebookResponse(courseId, course.name(), totalAssignments, rows);
    }

    public AssignmentAnalyticsResponse assignmentAnalytics(UUID teacherId, UUID assignmentId) {
        AnalyticsRepository.AssignmentStatsRow stats = requireAssignmentStats(assignmentId);
        ensureTeacherOwnsCourse(teacherId, stats.courseId());
        List<ScoreBand> bands = new ArrayList<>();
        java.util.Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (AnalyticsRepository.BandRow row : repository.scoreBands(assignmentId)) {
            counts.put(row.band(), (long) row.count());
        }
        for (String band : BAND_ORDER) {
            bands.add(new ScoreBand(band, counts.getOrDefault(band, 0L)));
        }
        return new AssignmentAnalyticsResponse(
                stats.assignmentId(), stats.title(), stats.submissionCount(), stats.gradedCount(),
                stats.averageScore(), stats.highestScore(), stats.lowestScore(), bands);
    }

    public MissingStudentResponse missingStudents(UUID teacherId, UUID assignmentId) {
        AnalyticsRepository.AssignmentStatsRow stats = requireAssignmentStats(assignmentId);
        ensureTeacherOwnsCourse(teacherId, stats.courseId());
        List<MissingStudentResponse.StudentEntry> items = repository.listMissingStudents(assignmentId);
        return new MissingStudentResponse(items, items.size());
    }

    public StudentCourseAnalyticsResponse studentAnalytics(UUID studentId, UUID courseId) {
        requireNotNull(studentId, "学生不能为空。");
        CourseRecord course = requireCourse(courseId);
        if (!curriculumRepository.studentAuthorizedForCourse(studentId, courseId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "该课程未对您开放。");
        }
        List<StudentCourseAnalyticsResponse.AssignmentProgress> items =
                repository.listStudentProgress(courseId, studentId);
        long submitted = items.stream().filter(StudentCourseAnalyticsResponse.AssignmentProgress::submitted).count();
        java.math.BigDecimal avg = items.stream()
                .filter(StudentCourseAnalyticsResponse.AssignmentProgress::submitted)
                .map(StudentCourseAnalyticsResponse.AssignmentProgress::myScore)
                .filter(score -> score != null)
                .reduce(java.math.BigDecimal::add)
                .map(sum -> sum.divide(java.math.BigDecimal.valueOf(Math.max(submitted, 1)), 2,
                        java.math.RoundingMode.HALF_UP))
                .orElse(null);
        return new StudentCourseAnalyticsResponse(
                courseId, course.name(), items.size(), submitted, avg, items);
    }

    /* ── 校验辅助 ── */

    private void ensureTeacherOwnsCourse(UUID teacherId, UUID courseId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师不能为空。");
        }
        requireCourse(courseId);
        if (!courseRepository.teacherOwnsCourse(courseId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能查看本人课程的学情。");
        }
    }

    private AnalyticsRepository.AssignmentStatsRow requireAssignmentStats(UUID assignmentId) {
        if (assignmentId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "作业不能为空。");
        }
        try {
            return repository.assignmentStats(assignmentId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ignored) {
            throw new ApiException(HttpStatus.NOT_FOUND, "作业不存在。");
        }
    }

    private CourseRecord requireCourse(UUID courseId) {
        if (courseId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "课程不能为空。");
        }
        return courseRepository.findCourseById(courseId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程不存在。"));
    }

    private static void requireNotNull(UUID value, String message) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }
}
