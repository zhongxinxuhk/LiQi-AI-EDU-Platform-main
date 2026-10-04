package cn.sec.hn.lqedu.learning;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 学习轨迹事件（持久层行记录 + 解析出的对象标题）。
 *
 * <p>与 {@link cn.sec.hn.lqedu.profile.LearningEventResponse} 字段一一对应但刻意分开：
 * 本类只表达「库表联合查询查出了什么」，接口层结构可独立演进。
 *
 * @param id          事件主键
 * @param userId      事件归属用户
 * @param eventType   事件类型枚举名（库里原样存的字符串，可能已是当前代码不认识的值）
 * @param objectType  对象类型；可能为 null（不指向具体对象的事件）
 * @param objectId    对象 ID；弱引用，对象可能已不存在
 * @param objectTitle 对象标题（按 {@code objectType} 解析）；<b>解析不到时为 null，不得编造</b>
 * @param courseId    对象所属课程 ID；解析不到时为 null
 * @param courseName  对象所属课程名；解析不到时为 null
 * @param createdAt   事件发生时间
 */
public record LearningEventRecord(
        UUID id,
        UUID userId,
        String eventType,
        String objectType,
        UUID objectId,
        String objectTitle,
        UUID courseId,
        String courseName,
        OffsetDateTime createdAt
) {
}
