package cn.sec.hn.lqedu.course;

import java.util.List;
import java.util.UUID;

/**
 * 课程基础信息创建/更新请求。
 * teacherIds / classIds 仅在创建时用于一次性绑定，更新接口只处理基础信息。
 */
public record CourseUpsertRequest(
        UUID schoolId,
        String code,
        String name,
        String description,
        List<UUID> teacherIds,
        List<UUID> classIds
) {
}