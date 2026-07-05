package cn.sec.hn.lqedu.academic;

import java.util.UUID;

public record ClassUpsertRequest(
        UUID schoolId,
        UUID departmentId,
        UUID majorId,
        String code,
        String name,
        String classType,
        Integer gradeYear,
        Boolean joinEnabled,
        String joinMode
) {
}
