package cn.sec.hn.lqedu.application;

/**
 * 申请状态（与 {@code V22__applications.sql} 的 CHECK 一致）。
 *
 * <p>按确认单 C4 本期不做撤回 / 撤销，状态机保持三态；如未来要做，另开迁移扩展。
 */
public enum ApplicationStatus {
    PENDING,
    APPROVED,
    REJECTED
}
