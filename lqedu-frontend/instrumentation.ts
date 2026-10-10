/**
 * Next.js 启动钩子（服务实例启动时执行一次）。
 *
 * 目的：让「配置错误」在启动期就炸掉，而不是在运行时被静默降级成某种业务现象。
 * 最典型的坑：`SESSION_SECRET` 配成占位符时，旧实现会让所有请求都被判成
 * 「未登录」（307 → /login），排查成本极高。
 *
 * 两条边界条件必须同时守住：
 * 1. **只在 Node 运行时校验** —— 生产构建会为 middleware 另起 Edge 运行时，
 *    那里没有也不需要这个密钥，不应因它缺失而阻断服务；
 * 2. **构建期跳过** —— `next.config.ts` 明确要求服务端变量只在运行时读取，
 *    以支持「同一份产物部署到不同环境」。若在构建期校验，就等于强迫构建机持有生产密钥。
 */
export async function register(): Promise<void> {
  if (process.env.NEXT_RUNTIME !== "nodejs") {
    return;
  }
  if (process.env.NEXT_PHASE === "phase-production-build") {
    return;
  }

  // 动态引入：避免把会话签名库打进 Edge 运行时的 bundle。
  const { assertSessionSecretConfigured } = await import("@/lib/auth/session-token");
  assertSessionSecretConfigured();

  // 令牌转发模式（P0-2 子束 1）：取值只在 legacy / dual / bearer 三档内，拼错 = 配置错误。
  // 不在启动期拦截的话，它会伪装成「灰度还没开始」（静默按 legacy 跑），直到后端先切模式
  // 引发大批 401 才被发现。独立小模块，避免把传输层依赖带进启动钩子。
  const { assertBackendAuthModeConfigured } = await import("@/lib/backend-auth-mode");
  assertBackendAuthModeConfigured();
}
