/**
 * BFF 侧令牌转发模式（`BACKEND_AUTH_MODE`，P0-2 子束 1）。
 *
 * <p>与后端 `LQEDU_AUTH_MODE`（{@code lqedu.auth.mode}）同枚举、同默认值（`legacy`），
 * 由运维成对推进 / 回退（见 `docs/P0-2鉴权模型改造立项报告.md` §六）。默认 `legacy`
 * 时 BFF 行为与改造前逐字一致 —— 升级代码本身零行为变化，灰度只由配置开启。
 *
 * <p>独立成小模块是为了让启动期校验（`instrumentation.ts`）不必引入传输层
 * （`lib/backend-api.ts` 会连带加载 `next/headers` 等运行时依赖）。
 */

export type BackendAuthMode = "legacy" | "dual" | "bearer";

/**
 * 解析当前模式。未知取值一律抛错（与后端 {@code AuthMode.from} 同口径），
 * 不静默按 legacy 继续跑 —— 那会把「灰度开关拼错」伪装成「灰度还没开始」，
 * 而真正的故障（后端已切模式）要等到大批请求 401 才暴露。
 */
export function backendAuthMode(): BackendAuthMode {
  const raw = process.env.BACKEND_AUTH_MODE?.trim().toLowerCase() ?? "";
  if (!raw || raw === "legacy") {
    return "legacy";
  }
  if (raw === "dual" || raw === "bearer") {
    return raw;
  }
  throw new Error(
    `未知的 BACKEND_AUTH_MODE：${process.env.BACKEND_AUTH_MODE}（可选：legacy / dual / bearer）。`,
  );
}

/** 启动期校验（快速失败），供 `instrumentation.ts` 调用。 */
export function assertBackendAuthModeConfigured(): void {
  backendAuthMode();
}
