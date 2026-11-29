package cn.sec.hn.lqedu.profile;

import java.math.BigDecimal;
import java.util.UUID;

/** 课程已发布考试成绩，均分按这些考试的满分加权后换算为百分制。 */
public record CourseExamGradeResponse(UUID courseId, String courseCode, String courseName,
                                      int gradedCount, BigDecimal averageScore) {
}
