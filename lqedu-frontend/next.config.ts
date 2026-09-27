import type { NextConfig } from "next";

/**
 * 服务器端环境变量一律在**运行时**读取（Next.js 服务端默认行为）。
 *
 * 不要使用 `compiler.defineServer` / `compiler.define` 把 `process.env.*`
 * 在构建期静态替换：那会把密钥烧进构建产物、且改配置必须重新构建，
 * 也会让「同一个产物部署到不同环境」失效。
 */
const nextConfig: NextConfig = {};

export default nextConfig;
