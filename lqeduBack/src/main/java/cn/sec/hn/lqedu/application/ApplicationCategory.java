package cn.sec.hn.lqedu.application;

/**
 * 申请类别（与 {@code V22__applications.sql} 的 CHECK 一致）。
 *
 * <p>六个枚举按确认单 C1 钉死（对应原页面的 6 类演示分类：算力资源 / 环境管理 /
 * 竞赛管理 / AI 工具 / 资源管理 / 安全管理）；业务变更时另开迁移追加。
 */
public enum ApplicationCategory {
    COMPUTE_RESOURCE,
    ENVIRONMENT,
    COMPETITION,
    AI_TOOL,
    RESOURCE,
    SECURITY
}
