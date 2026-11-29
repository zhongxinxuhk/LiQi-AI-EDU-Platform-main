package cn.sec.hn.lqedu.academic;

import java.util.UUID;

public record ClassResponse(
        UUID id,
        UUID schoolId,
        UUID departmentId,
        UUID majorId,
        String code,
        String name,
        String classType,
        Integer gradeYear,
        String joinCode,
        Boolean joinEnabled,
        String joinMode,
        String status,
        long studentCount,
        long pendingStudentCount,
        long teacherCount
) {
}
