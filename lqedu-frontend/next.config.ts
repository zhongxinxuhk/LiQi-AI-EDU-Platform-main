import type { NextConfig } from "next";

/**
 * 服务器端环境变量一律在**运行时**读取（Next.js 服务端默认行为）。
 *
 * 不要使用 `compiler.defineServer` / `compiler.define` 把 `process.env.*`
 * 在构建期静态替换：那会把密钥烧进构建产物、且改配置必须重新构建，
 * 也会让「同一个产物部署到不同环境」失效。
 */
/**
 * 全站基线安全响应头（P1-2 补收：浏览器 → BFF / 站点这一跳）。
 *
 * <p>① HSTS：本服务的 HTTPS 由入口网关终结，浏览器只在 HTTPS 响应上采纳该头，
 * HTTP 响应多写无副作用；② X-Frame-Options / Referrer-Policy / nosniff 为 OWASP 基线；
 * ③ 页面级的 script / style CSP 需要 nonce + 全站动态渲染（Next 16 官方路线），另行立项，
 * 本批只收口「无参数字符」的 BFF JSON 与站点基线头。
 */
const BASELINE_SECURITY_HEADERS = [
  { key: "Strict-Transport-Security", value: "max-age=31536000; includeSubDomains" },
  { key: "Referrer-Policy", value: "no-referrer" },
  { key: "X-Content-Type-Options", value: "nosniff" },
  { key: "X-Frame-Options", value: "DENY" },
];

/** JSON 类 BFF 响应的最小权限 CSP —— 与后端 SecurityConfig 的四件套保持同一口径。 */
const BFF_JSON_CSP =
  "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";

const nextConfig: NextConfig = {
  /**
   * ① 所有 BFF 响应统一禁止缓存。
   *
   * <p>`lib/backend-api.ts` 里的 `cache: "no-store"` 只管「服务端 → 后端」那一跳；
   * 「浏览器 → BFF」这一跳的响应头过去是空的。带鉴权的接口一旦被浏览器 / CDN /
   * 中间代理缓存，就可能把 A 用户的响应发给 B 用户 —— 在这里统一兜底，
   * 比指望上百个路由各自记得更可靠。
   *
   * <p>② 安全响应头三段式：基线（全站）→ BFF JSON 加严 → 工具同源代理豁免，
   * 规则按数组顺序应用、同键后写覆盖先写（Next 官方语义）。
   */
  async headers() {
    return [
      {
        source: "/:path*",
        headers: BASELINE_SECURITY_HEADERS,
      },
      {
        // 负向前瞻排除实验工具同源代理（/api/workspaces/:id/proxy/**）：它是被工作区页
        // iframe 嵌入的 HTML 文档（Jupyter / MLflow / TensorBoard），frame-deny 会直接击穿
        // 工作区页；该写法由 Next 内置 path-to-regexp 支持（next/dist/lib/try-to-parse-path）。
        source: "/api/:path((?!workspaces/[^/]+/proxy).*)?",
        headers: [
          { key: "Content-Security-Policy", value: BFF_JSON_CSP },
          { key: "Cache-Control", value: "no-store" },
        ],
      },
      {
        // 工具代理：仅允许同源页面嵌入（与 tool-shell 的 sandbox 口径一致），
        // 同时把基线里的 X-Frame-Options: DENY 覆盖为 SAMEORIGIN（同键后写生效）。
        source: "/api/workspaces/:sessionId/proxy/:path*",
        headers: [
          { key: "Content-Security-Policy", value: "frame-ancestors 'self'" },
          { key: "X-Frame-Options", value: "SAMEORIGIN" },
          { key: "Cache-Control", value: "no-store" },
        ],
      },
    ];
  },
};

export default nextConfig;
