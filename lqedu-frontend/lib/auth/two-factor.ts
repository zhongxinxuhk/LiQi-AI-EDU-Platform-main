/**
 * 两步验证（TOTP）的共享纯函数与契约类型。
 *
 * <p>调用方三处：BFF 路由（入参预校验）、学生设置卡（本地预校验 /
 * 状态解析）、单测。校验规则与后端 TwoFactorService 保持一致：
 * 认证器码为 6 位数字；备用码 10 位、取自去掉易混淆字符的 32 字符表。
 *
 * <p>这里刻意不做「宽松修复」（如把 O 当 0、I 当 1）：备用码字符表本身
 * 不包含 O/0/I/1，猜错用户的输入比直接拒绝更危险 —— 拒绝只损失一次重输，
 * 猜错会把「验证失败」变成「看起来验证成功」。
 */

export const TOTP_CODE_LENGTH = 6;
export const BACKUP_CODE_LENGTH = 10;
/** 与后端 TwoFactorService.BACKUP_ALPHABET 一致的 32 字符表。 */
export const BACKUP_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

/** 后端两步验证状态响应（GET /api/auth/me/two-factor）。 */
export type TwoFactorStatus = {
  enabled: boolean;
  pending: boolean;
  enabledAt: string | null;
  /** 未知时为 null —— 界面显示「—」，不得当作 0 个。 */
  backupCodesRemaining: number | null;
};

export type TwoFactorEnrollment = {
  secret: string;
  otpauthUri: string;
};

/** 6 位数字验证码；不合法返回 null。 */
export function normalizeTotpInput(value: unknown): string | null {
  if (typeof value !== "string") {
    return null;
  }
  const trimmed = value.trim();
  return new RegExp(`^\\d{${TOTP_CODE_LENGTH}}$`).test(trimmed) ? trimmed : null;
}

/** 备用码规范形式：大写、去掉分组连字符与空白；不满足字符表或长度返回 null。 */
export function normalizeBackupCode(value: unknown): string | null {
  if (typeof value !== "string") {
    return null;
  }
  const normalized = value.toUpperCase().replace(/[\s-]/g, "");
  if (normalized.length !== BACKUP_CODE_LENGTH) {
    return null;
  }
  for (const character of normalized) {
    if (!BACKUP_CODE_ALPHABET.includes(character)) {
      return null;
    }
  }
  return normalized;
}

/** TOTP 或备用码任一合法即通过（关闭两步验证时两种都接受）。 */
export function isTwoFactorCredential(value: unknown): boolean {
  return normalizeTotpInput(value) !== null || normalizeBackupCode(value) !== null;
}

/** 解析状态响应；契约被破坏（缺 enabled 布尔）时返回 null 由调用方报错，而不是猜测。 */
export function readTwoFactorStatus(value: unknown): TwoFactorStatus | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return null;
  }
  const record = value as Record<string, unknown>;
  if (typeof record.enabled !== "boolean") {
    return null;
  }
  return {
    enabled: record.enabled,
    pending: record.pending === true,
    enabledAt: typeof record.enabledAt === "string" ? record.enabledAt : null,
    backupCodesRemaining:
      typeof record.backupCodesRemaining === "number" && Number.isFinite(record.backupCodesRemaining)
        ? record.backupCodesRemaining
        : null,
  };
}