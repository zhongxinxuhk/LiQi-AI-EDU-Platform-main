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

function resolveConfigPath(): string {
  const candidates = [
    resolve(process.cwd(), "runtime-config.json"),
    resolve(process.cwd(), "..", "..", "runtime-config.json"),
  ];
  for (const p of candidates) {
    if (existsSync(/*turbopackIgnore: true*/ p)) return p;
  }
  return candidates[0];
}

let cachedMtimeMs = -1;
let cachedPath = "";
let cachedConfig: FrontendRuntimeConfig = DEFAULT_CONFIG;

function normalizeString(value: unknown, fallback: string): string {
  if (typeof value !== "string") return fallback;
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : fallback;
}

function applyEnvOverrides(base: FrontendRuntimeConfig): FrontendRuntimeConfig {
  return {
    backendApiUrl: normalizeString(process.env.LQEDU_BACKEND_API_URL, base.backendApiUrl).replace(/\/+$/, ""),
    backendAdminUsername: normalizeString(process.env.LQEDU_BACKEND_ADMIN_USERNAME, base.backendAdminUsername),
    backendAdminPassword: normalizeString(process.env.LQEDU_BACKEND_ADMIN_PASSWORD, base.backendAdminPassword),
    sessionSecret: normalizeString(process.env.LQEDU_SESSION_SECRET, base.sessionSecret),
    authSm2Seed: normalizeString(process.env.LQEDU_AUTH_SM2_SEED, base.authSm2Seed),
    chaoxingOauthUrl:
      typeof process.env.LQEDU_CHAOXING_OAUTH_URL === "string" && process.env.LQEDU_CHAOXING_OAUTH_URL.trim()
        ? process.env.LQEDU_CHAOXING_OAUTH_URL.trim()
        : base.chaoxingOauthUrl,
  };
}

/**
 * 读取运行期配置：
 * - 容器编排环境优先读取 LQEDU_BACKEND_API_URL 等环境变量（指向内网 http://gateway:8080）；
 * - 宝塔/宿主机 standalone 部署直接读取同级 runtime-config.json，按 mtime 自动热更新。
 */
export function getRuntimeConfig(): FrontendRuntimeConfig {
  try {
    const configPath = resolveConfigPath();
    if (!existsSync(/*turbopackIgnore: true*/ configPath)) {
      return applyEnvOverrides(DEFAULT_CONFIG);
    }
    const mtimeMs = statSync(/*turbopackIgnore: true*/ configPath).mtimeMs;
    if (mtimeMs === cachedMtimeMs && configPath === cachedPath) {
      return applyEnvOverrides(cachedConfig);
    }
    const raw = JSON.parse(readFileSync(/*turbopackIgnore: true*/ configPath, "utf8")) as Partial<Record<keyof FrontendRuntimeConfig, unknown>>;
    cachedConfig = {
      backendApiUrl: normalizeString(raw.backendApiUrl, DEFAULT_CONFIG.backendApiUrl).replace(/\/+$/, ""),
      backendAdminUsername: normalizeString(raw.backendAdminUsername, DEFAULT_CONFIG.backendAdminUsername),
      backendAdminPassword: normalizeString(raw.backendAdminPassword, DEFAULT_CONFIG.backendAdminPassword),
      sessionSecret: normalizeString(raw.sessionSecret, DEFAULT_CONFIG.sessionSecret),
      authSm2Seed: normalizeString(raw.authSm2Seed, DEFAULT_CONFIG.authSm2Seed),
      chaoxingOauthUrl: typeof raw.chaoxingOauthUrl === "string" ? raw.chaoxingOauthUrl.trim() : "",
    };
    cachedPath = configPath;
    cachedMtimeMs = mtimeMs;
    return applyEnvOverrides(cachedConfig);
  } catch (error) {
    console.warn("Failed to load runtime-config.json, using defaults:", error);
    return applyEnvOverrides(DEFAULT_CONFIG);
  }
}
