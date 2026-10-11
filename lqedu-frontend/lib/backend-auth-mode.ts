/**
 * BFF 侧令牌转发模式（`BACKEND_AUTH_MODE`，P0-2 子束 1；子束 4 后固定终态 `bearer`）。
 *
 * <p>与后端 `LQEDU_AUTH_MODE` 同口径：legacy / dual 档位已随 P0-2 子束 4 删除，
 * 配置写入它们是启动错误（回退方式 = 回滚发布版本，见 `docs/P0-2鉴权模型改造立项报告.md` §六）。
 * 业务请求只搬运会话内嵌的用户令牌（Bearer）；服务账号 Basic 只保留登录前系统端点
 * （`/api/admin/auth/**`，见 `lib/backend-api.ts`）。
 *
 * <p>独立成小模块是为了让启动期校验（`instrumentation.ts`）不必引入传输层
 * （`lib/backend-api.ts` 会连带加载 `next/headers` 等运行时依赖）。
 */

export type BackendAuthMode = "bearer";

/**
 * 解析当前模式。已退场 / 未知取值一律抛错（与后端 {@code AuthMode.from} 同口径），
 * 不静默降级 —— 那会把「开关拼错」伪装成「配置还没生效」，而真正的故障
 * （两端模式不一致）要等到大批请求 401 才暴露。
 */
export function backendAuthMode(): BackendAuthMode {
  const raw = process.env.BACKEND_AUTH_MODE?.trim().toLowerCase() ?? "";
  if (!raw || raw === "bearer") {
    return "bearer";
  }
  if (raw === "legacy" || raw === "dual") {
    throw new Error(
      `BACKEND_AUTH_MODE=${raw} 已随 P0-2 子束 4 退场（终态仅 bearer）；回退请回滚发布版本。`,
    );
  }
  throw new Error(
    `未知的 BACKEND_AUTH_MODE：${process.env.BACKEND_AUTH_MODE}（终态仅支持 bearer）。`,
  );
}

/** 启动期校验（快速失败），供 `instrumentation.ts` 调用。 */
export function assertBackendAuthModeConfigured(): void {
  backendAuthMode();
}
