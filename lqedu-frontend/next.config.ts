import type { NextConfig } from "next";

import { existsSync, readFileSync } from "node:fs";
import { resolve } from "node:path";

// Next 默认只读本目录的 .env；这里补读仓库根 .env，与后端保持同一份配置
function loadRootEnv() {
  const file = resolve(process.cwd(), "..", ".env");
  if (!existsSync(file)) return;
  for (const raw of readFileSync(file, "utf8").split("\n")) {
    const line = raw.trim();
    if (!line || line.startsWith("#")) continue;
    const eq = line.indexOf("=");
    if (eq <= 0) continue;
    const key = line.slice(0, eq).trim();
    const value = line.slice(eq + 1).trim().replace(/^["']|["']$/g, "");
    if (process.env[key] === undefined) process.env[key] = value;
  }
}
loadRootEnv();


const SERVER_ENV_NAMES = [
  "BACKEND_API_URL",
  "BACKEND_API_INTERNAL_URL",
  "BACKEND_API_PUBLIC_URL",
  "BACKEND_ADMIN_USERNAME",
  "BACKEND_ADMIN_PASSWORD",
  "SESSION_SECRET",
  "AUTH_SM2_SEED",
  "CHAOXING_OAUTH_URL",
] as const;

const defineServer: Record<string, string> = {};

for (const name of SERVER_ENV_NAMES) {
  const value = process.env[name];
  if (value) {
    defineServer[`process.env.${name}`] = value;
  }
}

const nextConfig: NextConfig = {
  compiler: {
    defineServer,
  },
};

export default nextConfig;
