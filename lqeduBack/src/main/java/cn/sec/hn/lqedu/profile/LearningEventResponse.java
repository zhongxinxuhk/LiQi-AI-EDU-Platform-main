package cn.sec.hn.lqedu.profile;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 一条学习轨迹记录。
 *
 * @param id          事件主键（前端列表 key，不用下标）
 * @param type        事件类型枚举名；可能是当前代码已不认识的旧值
 * @param label       中文动作名；<b>类型无法解析时为 null</b>，前端降级显示「学习记录」
 * @param objectType  对象类型；可能为 null
 * @param objectId    对象 ID；弱引用，对象可能已不存在
 * @param objectTitle 对象标题；<b>解析不到时为 null，前端不得编造标题</b>
 * @param courseId    所属课程 ID；解析不到时为 null
 * @param courseName  所属课程名；解析不到时为 null
 * @param occurredAt  事件发生时间；前端自行换算相对时间（「2 小时前」这类文案不在后端生成，
 *                    否则同一份响应缓存后时间就失真了）
 */
public record LearningEventResponse(
        UUID id,
        String type,
        String label,
        String objectType,
        UUID objectId,
        String objectTitle,
        UUID courseId,
        String courseName,
        OffsetDateTime occurredAt
) {
}
