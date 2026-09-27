package cn.sec.hn.lqedu.dashboard;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 管理端数据看板聚合响应。
 *
 * <p>对应方案文档 §4.1「管理·数据看板」新增聚合接口
 * {@code GET /api/admin/dashboard/summary}，用于替换前端
 * {@code app/admin/dashboard/page.tsx} 中写死的
 * {@code METRICS / RESOURCES / ALERTS / OPERATIONS / SERVICES} 五组常量，
 * 并避免前端为拼装看板而发起 N 次请求。
 *
 * <p>字段可见性说明（对应方案文档 §四 分类定义）：
 * <ul>
 *   <li>计数类指标与审计事件：A 类，本接口真实返回；</li>
 *   <li>中间件健康：A 类（{@code /api/system/middleware/health} 已有），复用返回；</li>
 *   <li>资源用量（CPU/内存/GPU/存储）属 C 类、告警中心属 B 类，
 *       当前均未接入，<b>不返回数字</b>，一律写入 {@link #notIntegrated}，
 *       由前端显式渲染「未接入」标注。</li>
 * </ul>
 */
public record AdminDashboardSummaryResponse(
        long userCount,
        long courseCount,
        long experimentTemplateCount,
        long assignmentCount,
        long auditEventsLast24h,
        Instant generatedAt,
        MiddlewareSummary middleware,
        List<RecentAuditEvent> recentAuditEvents,
        List<String> notIntegrated
) {

    /** 中间件健康汇总，组件明细已由后端脱敏（不含主机、连接串、异常堆栈）。 */
    public record MiddlewareSummary(
            String status,
            Instant checkedAt,
            long total,
            long up,
            long down,
            List<Component> components
    ) {
    }

    public record Component(
            String name,
            String status,
            long latencyMs
    ) {
    }

    /** 最近审计事件，用于看板「最近操作」面板。 */
    public record RecentAuditEvent(
            String action,
            String actor,
            String target,
            boolean success,
            OffsetDateTime at
    ) {
    }
}
