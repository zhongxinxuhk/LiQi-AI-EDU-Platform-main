/**
 * 服务端环境变量读取工具。
 *
 * 约定：
 * - 凭据与后端地址类配置必须显式提供，任何环境都不接受回退值 —— {@link requiredEnv}；
 * - 密钥类配置一旦显式提供就强制强度校验，生产环境禁止回退到开发默认值 —— {@link requiredSecretEnv}。
 */

/** 明显属于占位符 / 弱值的密钥形态。 */
const PLACEHOLDER_SECRET_PATTERN =
  /change[-_ ]?me|change-in-production|dev[-_ ]?secret|placeholder|^(admin|password|secret|test)$/i;

/**
 * 必须由环境变量显式提供；缺失即抛错，任何环境都不回退。
 * 适用于凭据、后端基址等「缺了就一定工作不正常」的配置。
 */
export function requiredEnv(value: string | undefined, name: string): string {
  const resolved = value?.trim();
  if (!resolved) {
    throw new Error(`Missing required server environment variable: ${name}`);
  }
  return resolved;
}

export interface SecretEnvOptions {
  /** 允许的最小长度 */
  minLength: number;
  /** 仅非生产环境可用的开发回退值 */
  developmentFallback: string;
}

/**
 * 密钥类配置：
 * - 显式提供时，强制长度与占位符校验；
 * - 未提供时，仅非生产环境回退到开发值，生产环境直接抛错。
 */
export function requiredSecretEnv(
  value: string | undefined,
  name: string,
  options: SecretEnvOptions,
): string {
  const resolved = value?.trim();

  if (!resolved) {
    if (process.env.NODE_ENV === "production") {
      throw new Error(`Missing required secret environment variable: ${name}`);
    }
    return options.developmentFallback;
  }

  if (resolved.length < options.minLength) {
    throw new Error(`${name} must be at least ${options.minLength} characters long.`);
  }
  if (PLACEHOLDER_SECRET_PATTERN.test(resolved)) {
    throw new Error(`${name} looks like a placeholder value; provide a strong random secret.`);
  }
  return resolved;
}
