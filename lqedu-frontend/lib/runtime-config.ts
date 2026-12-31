import { existsSync, readFileSync, statSync } from "node:fs";
import { resolve } from "node:path";

export interface FrontendRuntimeConfig {
  backendApiUrl: string;
  backendAdminUsername: string;
  backendAdminPassword: string;
  sessionSecret: string;
  authSm2Seed: string;
  chaoxingOauthUrl: string;
}

const DEFAULT_CONFIG: FrontendRuntimeConfig = {
  backendApiUrl: "http://127.0.0.1:8080",
  backendAdminUsername: "admin",
  backendAdminPassword: "admin",
  sessionSecret: "lqedu-dev-secret-key-change-in-production",
  authSm2Seed: "lqedu-auth-dev-sm2-seed",
  chaoxingOauthUrl: "",
};

const CONFIG_PATH = resolve(process.cwd(), "runtime-config.json");

let cachedMtimeMs = -1;
let cachedConfig: FrontendRuntimeConfig = DEFAULT_CONFIG;

function normalizeString(value: unknown, fallback: string): string {
  if (typeof value !== "string") return fallback;
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : fallback;
}

/**
 * 读取根目录（standalone 部署时与 server.js 同级）的 runtime-config.json。
 * 按文件 mtime 自动热更新，修改端口或地址后无需重新构建。
 */
export function getRuntimeConfig(): FrontendRuntimeConfig {
  try {
    if (!existsSync(CONFIG_PATH)) {
      return DEFAULT_CONFIG;
    }
    const mtimeMs = statSync(CONFIG_PATH).mtimeMs;
    if (mtimeMs === cachedMtimeMs) {
      return cachedConfig;
    }
    const raw = JSON.parse(readFileSync(CONFIG_PATH, "utf8")) as Partial<Record<keyof FrontendRuntimeConfig, unknown>>;
    cachedConfig = {
      backendApiUrl: normalizeString(raw.backendApiUrl, DEFAULT_CONFIG.backendApiUrl).replace(/\/+$/, ""),
      backendAdminUsername: normalizeString(raw.backendAdminUsername, DEFAULT_CONFIG.backendAdminUsername),
      backendAdminPassword: normalizeString(raw.backendAdminPassword, DEFAULT_CONFIG.backendAdminPassword),
      sessionSecret: normalizeString(raw.sessionSecret, DEFAULT_CONFIG.sessionSecret),
      authSm2Seed: normalizeString(raw.authSm2Seed, DEFAULT_CONFIG.authSm2Seed),
      chaoxingOauthUrl: typeof raw.chaoxingOauthUrl === "string" ? raw.chaoxingOauthUrl.trim() : "",
    };
    cachedMtimeMs = mtimeMs;
    return cachedConfig;
  } catch (error) {
    console.warn("Failed to load runtime-config.json, using defaults:", error);
    return DEFAULT_CONFIG;
  }
}
