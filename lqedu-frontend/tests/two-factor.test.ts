import { describe, expect, it } from "vitest";
import {
  BACKUP_CODE_ALPHABET,
  isTwoFactorCredential,
  normalizeBackupCode,
  normalizeTotpInput,
  readTwoFactorStatus,
} from "@/lib/auth/two-factor";
import { getTranslations } from "@/lib/static-translations";

describe("两步验证入参规范（P1-20）", () => {
  it("认证器验证码：恰 6 位数字，允许首尾空白", () => {
    expect(normalizeTotpInput("012345")).toBe("012345");
    expect(normalizeTotpInput(" 123456 ")).toBe("123456");
    expect(normalizeTotpInput("12345")).toBeNull();
    expect(normalizeTotpInput("1234567")).toBeNull();
    expect(normalizeTotpInput("12345a")).toBeNull();
    expect(normalizeTotpInput(undefined)).toBeNull();
    expect(normalizeTotpInput(123456)).toBeNull();
  });

  it("备用码：大写、去分组连字符与空白；歧义字符（O/0/I/1）直接拒绝而不是猜测", () => {
    expect(normalizeBackupCode("abcde-fghjk")).toBe("ABCDEFGHJK");
    expect(normalizeBackupCode("ABCD EFGH JK")).toBe("ABCDEFGHJK");
    expect(normalizeBackupCode("ABCDEFGHJK")).toBe("ABCDEFGHJK");
    expect(normalizeBackupCode("ABCDEFGHJ")).toBeNull();
    expect(normalizeBackupCode("ABCDEFGHJKL")).toBeNull();
    expect(normalizeBackupCode("ABCDEFGHI0")).toBeNull();
    expect(normalizeBackupCode("ABCDE0FGHJ")).toBeNull();
    expect(normalizeBackupCode(null)).toBeNull();
  });

  it("关闭两步验证时两种凭证都接受", () => {
    expect(isTwoFactorCredential("123456")).toBe(true);
    expect(isTwoFactorCredential("abcde-fghjk")).toBe(true);
    expect(isTwoFactorCredential("12345")).toBe(false);
    expect(isTwoFactorCredential("hello")).toBe(false);
    expect(isTwoFactorCredential("")).toBe(false);
  });

  it("备用码字符表与后端一致：不含 I / O / 0 / 1", () => {
    expect(BACKUP_CODE_ALPHABET).toHaveLength(32);
    for (const ambiguous of ["I", "O", "0", "1"]) {
      expect(BACKUP_CODE_ALPHABET).not.toContain(ambiguous);
    }
  });
});

describe("两步验证状态解析", () => {
  it("正常响应解析为四字段", () => {
    expect(
      readTwoFactorStatus({
        enabled: true,
        pending: false,
        enabledAt: "2026-10-07T08:00:00Z",
        backupCodesRemaining: 7,
      }),
    ).toEqual({
      enabled: true,
      pending: false,
      enabledAt: "2026-10-07T08:00:00Z",
      backupCodesRemaining: 7,
    });
  });

  it("契约被破坏（缺 enabled 布尔）返回 null，由调用方报错而不是猜测", () => {
    expect(readTwoFactorStatus(null)).toBeNull();
    expect(readTwoFactorStatus("enabled")).toBeNull();
    expect(readTwoFactorStatus({})).toBeNull();
    expect(readTwoFactorStatus({ enabled: "true" })).toBeNull();
  });

  it("剩余备用码取不到时为 null（界面显示「—」），不得当作 0", () => {
    expect(readTwoFactorStatus({ enabled: true, backupCodesRemaining: undefined })?.backupCodesRemaining).toBeNull();
    expect(readTwoFactorStatus({ enabled: true, backupCodesRemaining: "3" })?.backupCodesRemaining).toBeNull();
    expect(readTwoFactorStatus({ enabled: true, backupCodesRemaining: 0 })?.backupCodesRemaining).toBe(0);
  });
});

describe("两步验证文案键", () => {
  it("状态机用到的关键键都真实存在于 Student.settings.account", () => {
    const t = getTranslations("Student.settings");
    for (const key of [
      "account.twoFactor",
      "account.twoFactorDesc",
      "account.twoFactorAction",
      "account.twoFactorEnabledBadge",
      "account.twoFactorDisabledBadge",
      "account.twoFactorCodeLabel",
      "account.twoFactorConfirm",
      "account.twoFactorDisable",
      "account.twoFactorDisableConfirm",
      "account.twoFactorBackupTitle",
      "account.twoFactorBackupSaved",
      "account.twoFactorOperationFailed",
    ]) {
      expect(t(key), key).not.toBe(key);
    }
  });

  it("登录页第二步的键存在于 Login.university", () => {
    const t = getTranslations("Login.university");
    for (const key of ["errTotpRequired", "twoFactorPlaceholder", "twoFactorHint", "verifyAndLogin"]) {
      expect(t(key), key).not.toBe(key);
    }
  });
});