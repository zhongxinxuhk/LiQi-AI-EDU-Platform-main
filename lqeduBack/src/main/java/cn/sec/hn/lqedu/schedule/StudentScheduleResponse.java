package cn.sec.hn.lqedu.schedule;

import java.util.List;
import java.util.UUID;

/**
 * 学生课表响应。
 *
 * @param studentId     被查询的学生（由 BFF 用会话身份填充）
 * @param week          本次过滤的教学周；<b>null 表示未按周过滤（返回全部生效时段）</b>
 * @param slots         时段列表，按 weekday、period 升序
 * @param notIntegrated 本模块涉及但尚无数据源的能力说明，前端据此渲染「未接入」
 */
public record StudentScheduleResponse(
        UUID studentId,
        Integer week,
        List<ScheduleSlotResponse> slots,
        List<String> notIntegrated
) {
}
