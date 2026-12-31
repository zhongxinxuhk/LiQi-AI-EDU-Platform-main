import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // 输出独立可部署目录 .next/standalone，配合同级 runtime-config.json 免编译修改后端地址
  output: "standalone",
};

export default nextConfig;
