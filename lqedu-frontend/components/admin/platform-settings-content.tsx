"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Save, Globe, Bell, Shield, Palette, Info } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Separator } from "@/components/ui/separator";
import { FeishuIdpSettings } from "@/components/admin/feishu-idp-settings";
import { TodayCampusIdpSettings } from "@/components/admin/today-campus-idp-settings";
import { SmtpMailSettings } from "@/components/admin/smtp-mail-settings";
import { AccountProfileSettings } from "@/components/account/account-profile-settings";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";

/**
 * 平台设置（真实数据，第 5 期第 4 子束）。
 *
 * <p>对应方案文档 §4.2「管理端·平台设置」：新增 {@code sys_platform_setting}
 * 表（{@code setting_key} + {@code value} JSONB）与读写接口。基础 / 通知 /
 * 安全 / 外观四组全部改为受控组件，「保存设置」真实落库；表为空时呈现
 * 「未配置」（空输入 / 开关关闭 / 无选中项），绝不回退到演示值（P1-15）。
 *
 * <p><b>版式与原版逐块保持一致</b>：同样的标题栏与保存按钮、同样的四张卡片、
 * 同样的输入框 / 开关 / 主题按钮 / 色板；只是把 {@code defaultValue} 换成受控值、
 * 把死控件接到真实接口。
 *
 * <p><b>「已保存」≠「已生效」</b>：通知下发通道、安全策略执行、外观下发链路
 * 尚未接入 —— 后端 {@code notIntegrated} 随响应声明，本页在底部原样标注
 * 「未接入」，不以已持久化冒充已生效。
 */

/** 外观主题按钮（取值与后端 PlatformSettingKey 的枚举同源）。 */
const THEMES = [
  { value: "light", labelKey: "themeLight" },
  { value: "dark", labelKey: "themeDark" },
  { value: "system", labelKey: "themeSystem" },
] as const;

/** 主题色板（`key` 与后端 allowedValues 同源；class 为原版色值）。 */
const COLORS = [
  { key: "purple", className: "bg-purple-700" },
  { key: "violet", className: "bg-violet-700" },
  { key: "fuchsia", className: "bg-fuchsia-700" },
  { key: "amber", className: "bg-amber-600" },
] as const;

type BasicForm = {
  platformName: string;
  platformUrl: string;
  adminEmail: string;
  icpNumber: string;
};

type NotificationForm = {
  emailEnabled: boolean;
  smsEnabled: boolean;
  systemEnabled: boolean;
};

type SecurityForm = {
  sessionTimeoutMinutes: string;
  maxLoginAttempts: string;
  twoFactorEnabled: boolean;
};

type AppearanceForm = {
  defaultTheme: string | null;
  primaryColor: string | null;
};

type FormState = {
  basic: BasicForm;
  notifications: NotificationForm;
  security: SecurityForm;
  appearance: AppearanceForm;
};

const EMPTY_FORM: FormState = {
  basic: { platformName: "", platformUrl: "", adminEmail: "", icpNumber: "" },
  notifications: { emailEnabled: false, smsEnabled: false, systemEnabled: false },
  security: { sessionTimeoutMinutes: "", maxLoginAttempts: "", twoFactorEnabled: false },
  appearance: { defaultTheme: null, primaryColor: null },
};

/* ══════════════════════════════════════════════════════════════════
   契约校验：渲染期会解引用的字段逐一读取，形状不符回落未配置口径，
   避免一条坏数据打崩整页（见技术约定 #6）
   ══════════════════════════════════════════════════════════════════ */

function asRecord(value: unknown): Record<string, unknown> {
  return value !== null && typeof value === "object" ? (value as Record<string, unknown>) : {};
}

const asText = (value: unknown) => (typeof value === "string" ? value : "");

const asIntegerText = (value: unknown) =>
  typeof value === "number" && Number.isFinite(value) ? String(value) : "";

const asBoolean = (value: unknown) => value === true;

const asEnum = (value: unknown, allowed: readonly string[]) =>
  typeof value === "string" && allowed.includes(value) ? value : null;

function readView(body: unknown) {
  const root = asRecord(body);
  const basic = asRecord(root.basic);
  const notifications = asRecord(root.notifications);
  const security = asRecord(root.security);
  const appearance = asRecord(root.appearance);
  const notIntegrated = Array.isArray(root.notIntegrated)
    ? root.notIntegrated.filter((item): item is string => typeof item === "string")
    : [];
  const form: FormState = {
    basic: {
      platformName: asText(basic.platformName),
      platformUrl: asText(basic.platformUrl),
      adminEmail: asText(basic.adminEmail),
      icpNumber: asText(basic.icpNumber),
    },
    notifications: {
      emailEnabled: asBoolean(notifications.emailEnabled),
      smsEnabled: asBoolean(notifications.smsEnabled),
      systemEnabled: asBoolean(notifications.systemEnabled),
    },
    security: {
      sessionTimeoutMinutes: asIntegerText(security.sessionTimeoutMinutes),
      maxLoginAttempts: asIntegerText(security.maxLoginAttempts),
      twoFactorEnabled: asBoolean(security.twoFactorEnabled),
    },
    appearance: {
      defaultTheme: asEnum(appearance.defaultTheme, THEMES.map((theme) => theme.value)),
      primaryColor: asEnum(appearance.primaryColor, COLORS.map((color) => color.key)),
    },
  };
  return { form, notIntegrated };
}

/** 数字输入 → 接口载荷：空 = 清除（null）；非法文本原样交给后端 400，不静默清除。 */
function toIntegerPayload(text: string): number | string | null {
  const trimmed = text.trim();
  if (trimmed === "") {
    return null;
  }
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : trimmed;
}

function ToggleSwitch({
  checked,
  disabled,
  label,
  onChange,
}: {
  checked: boolean;
  disabled: boolean;
  label: string;
  onChange: (next: boolean) => void;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      onClick={() => onChange(!checked)}
      className={`flex h-6 w-11 items-center rounded-full p-0.5 transition ${
        checked ? "bg-primary" : "bg-muted"
      }${disabled ? " cursor-not-allowed opacity-60" : ""}`}
    >
      <span className={`size-5 rounded-full bg-white transition-transform ${checked ? "translate-x-5" : ""}`} />
    </button>
  );
}

export function PlatformSettingsContent({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = getTranslations("Admin.settings");
  const [form, setForm] = useState<FormState>(EMPTY_FORM);
  const [notIntegrated, setNotIntegrated] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState("");
  const [saved, setSaved] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError("");
    try {
      const response = await fetch("/api/admin/platform-settings", {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body?.message ?? t("loadFailed"));
      }
      const view = readView(body);
      setForm(view.form);
      setNotIntegrated(view.notIntegrated);
    } catch (error) {
      // 加载失败时不落空态：卡片保留但整体禁用，错误横幅说明原因
      setLoadError(error instanceof Error ? error.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const update = useCallback((updater: (current: FormState) => FormState) => {
    setForm(updater);
    setSaved(false);
    setSaveError("");
  }, []);

  async function save() {
    setSaving(true);
    setSaveError("");
    setSaved(false);
    try {
      const response = await fetch("/api/admin/platform-settings", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({
          basic: { ...form.basic },
          notifications: { ...form.notifications },
          security: {
            sessionTimeoutMinutes: toIntegerPayload(form.security.sessionTimeoutMinutes),
            maxLoginAttempts: toIntegerPayload(form.security.maxLoginAttempts),
            twoFactorEnabled: form.security.twoFactorEnabled,
          },
          appearance: { ...form.appearance },
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body?.message ?? t("saveFailed"));
      }
      const view = readView(body);
      setForm(view.form);
      setNotIntegrated(view.notIntegrated);
      setSaved(true);
    } catch (error) {
      setSaveError(error instanceof Error ? error.message : t("saveFailed"));
    } finally {
      setSaving(false);
    }
  }

  const disabled = loading || Boolean(loadError) || saving;

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2" onClick={() => void save()} disabled={disabled}>
          <Save className="size-4" /> {saving ? t("saving") : t("save")}
        </Button>
      </div>

      {loading && <p className="text-sm text-muted-foreground">{t("loading")}</p>}
      {loadError && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{loadError}</p>
      )}
      {saveError && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{saveError}</p>
      )}
      {saved && (
        <p className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">
          {t("saved")}
        </p>
      )}

      <AccountProfileSettings identity={identity} />

      {/* 基础设置 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Globe className="size-4 text-primary" />
            {t("basic")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("platformName")}</label>
              <Input
                value={form.basic.platformName}
                onChange={(event) =>
                  update((current) => ({ ...current, basic: { ...current.basic, platformName: event.target.value } }))
                }
                disabled={disabled}
              />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("platformUrl")}</label>
              <Input
                value={form.basic.platformUrl}
                onChange={(event) =>
                  update((current) => ({ ...current, basic: { ...current.basic, platformUrl: event.target.value } }))
                }
                disabled={disabled}
              />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("adminEmail")}</label>
              <Input
                value={form.basic.adminEmail}
                onChange={(event) =>
                  update((current) => ({ ...current, basic: { ...current.basic, adminEmail: event.target.value } }))
                }
                disabled={disabled}
              />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("icpNumber")}</label>
              <Input
                value={form.basic.icpNumber}
                onChange={(event) =>
                  update((current) => ({ ...current, basic: { ...current.basic, icpNumber: event.target.value } }))
                }
                disabled={disabled}
              />
            </div>
          </div>
        </CardContent>
      </Card>

      {/* 通知设置 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Bell className="size-4 text-primary" />
            {t("notifications")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {[
            { key: "emailEnabled" as const, label: t("emailNotify"), desc: t("emailNotifyDesc") },
            { key: "smsEnabled" as const, label: t("smsNotify"), desc: t("smsNotifyDesc") },
            { key: "systemEnabled" as const, label: t("systemNotify"), desc: t("systemNotifyDesc") },
          ].map((item) => (
            <div key={item.key} className="flex items-center justify-between rounded-lg border p-4">
              <div>
                <p className="text-sm font-medium">{item.label}</p>
                <p className="text-xs text-muted-foreground">{item.desc}</p>
              </div>
              <ToggleSwitch
                checked={form.notifications[item.key]}
                disabled={disabled}
                label={item.label}
                onChange={(next) =>
                  update((current) => ({
                    ...current,
                    notifications: { ...current.notifications, [item.key]: next },
                  }))
                }
              />
            </div>
          ))}
        </CardContent>
      </Card>

      {/* 安全设置 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Shield className="size-4 text-primary" />
            {t("security")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("sessionTimeout")}</label>
              <Input
                value={form.security.sessionTimeoutMinutes}
                onChange={(event) =>
                  update((current) => ({
                    ...current,
                    security: { ...current.security, sessionTimeoutMinutes: event.target.value },
                  }))
                }
                type="number"
                min={1}
                max={1440}
                disabled={disabled}
              />
              <p className="text-xs text-muted-foreground">{t("sessionTimeoutDesc")}</p>
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("maxLoginAttempts")}</label>
              <Input
                value={form.security.maxLoginAttempts}
                onChange={(event) =>
                  update((current) => ({
                    ...current,
                    security: { ...current.security, maxLoginAttempts: event.target.value },
                  }))
                }
                type="number"
                min={1}
                max={100}
                disabled={disabled}
              />
              <p className="text-xs text-muted-foreground">{t("maxLoginAttemptsDesc")}</p>
            </div>
          </div>
          <Separator />
          <div className="flex items-center justify-between rounded-lg border p-4">
            <div>
              <p className="text-sm font-medium">{t("twoFactor")}</p>
              <p className="text-xs text-muted-foreground">{t("twoFactorDesc")}</p>
            </div>
            <ToggleSwitch
              checked={form.security.twoFactorEnabled}
              disabled={disabled}
              label={t("twoFactor")}
              onChange={(next) =>
                update((current) => ({
                  ...current,
                  security: { ...current.security, twoFactorEnabled: next },
                }))
              }
            />
          </div>
        </CardContent>
      </Card>

      <FeishuIdpSettings />
      <TodayCampusIdpSettings />
      <SmtpMailSettings />

      {/* 外观设置 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Palette className="size-4 text-primary" />
            {t("appearance")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("defaultTheme")}</label>
              <div className="flex gap-2">
                {THEMES.map((theme) => (
                  <Button
                    key={theme.value}
                    variant={form.appearance.defaultTheme === theme.value ? "outline" : "ghost"}
                    size="sm"
                    disabled={disabled}
                    onClick={() =>
                      update((current) => ({
                        ...current,
                        appearance: { ...current.appearance, defaultTheme: theme.value },
                      }))
                    }
                  >
                    {t(theme.labelKey)}
                  </Button>
                ))}
              </div>
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("primaryColor")}</label>
              <div className="flex gap-2">
                {COLORS.map((color) => (
                  <button
                    key={color.key}
                    type="button"
                    aria-label={color.key}
                    disabled={disabled}
                    onClick={() =>
                      update((current) => ({
                        ...current,
                        appearance: { ...current.appearance, primaryColor: color.key },
                      }))
                    }
                    className={`size-8 rounded-lg ${color.className} ring-2 ring-offset-2 ${
                      form.appearance.primaryColor === color.key ? "ring-primary" : "ring-transparent"
                    }${disabled ? " cursor-not-allowed opacity-60" : ""}`}
                  />
                ))}
              </div>
            </div>
          </div>
        </CardContent>
      </Card>

      {!loading && !loadError && notIntegrated.length > 0 && (
        <div className="rounded-lg border border-dashed px-4 py-3">
          <div className="flex items-center gap-2">
            <Info className="size-4 shrink-0 text-muted-foreground" />
            <p className="text-sm font-medium">{t("notIntegratedTitle")}</p>
            <Badge variant="outline" className="ml-auto shrink-0 text-[11px]">
              {t("notIntegratedBadge")}
            </Badge>
          </div>
          <ul className="mt-2 space-y-1">
            {notIntegrated.map((item) => (
              <li key={item} className="text-xs leading-relaxed text-muted-foreground">
                · {item}
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
