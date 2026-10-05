import type { NextConfig } from "next";

/**
 * 服务器端环境变量一律在**运行时**读取（Next.js 服务端默认行为）。
 *
 * 不要使用 `compiler.defineServer` / `compiler.define` 把 `process.env.*`
 * 在构建期静态替换：那会把密钥烧进构建产物、且改配置必须重新构建，
 * 也会让「同一个产物部署到不同环境」失效。
 */
const nextConfig: NextConfig = {
  /**
   * 所有 BFF 响应统一禁止缓存。
   *
   * <p>`lib/backend-api.ts` 里的 `cache: "no-store"` 只管「服务端 → 后端」那一跳；
   * 「浏览器 → BFF」这一跳的响应头过去是空的。带鉴权的接口一旦被浏览器 / CDN /
   * 中间代理缓存，就可能把 A 用户的响应发给 B 用户 —— 在这里统一兜底，
   * 比指望上百个路由各自记得更可靠。
   */
  async headers() {
    return [
      {
        source: "/api/:path*",
        headers: [{ key: "Cache-Control", value: "no-store" }],
      },
    ];
  },
};

export default nextConfig;
