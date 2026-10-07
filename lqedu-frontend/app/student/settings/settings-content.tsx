"use client";

import { useCallback, useEffect, useState } from "react";
import { QRCode } from "antd";
import { getTranslations } from "@/lib/static-translations";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Separator } from "@/components/ui/separator";
import { AccountProfileSettings } from "@/components/account/account-profile-settings";
import { AuditLogViewer } from "@/components/account/audit-log-viewer";
import { PreferenceToggle } from "@/components/student/preference-toggle";
import {
  NotIntegratedNote,
  PreferenceError,
  PreferenceLoading,
} from "@/components/student/preference-feedback";
import { useStudentPreferences } from "@/lib/student/preferences";
import {
  readTwoFactorStatus,
  type TwoFactorEnrollment,
  type TwoFactorStatus,
} from "@/lib/auth/two-factor";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import {
  Shield,
  Bell,
  Lock,
  Eye,
  Smartphone,
  Monitor,
  Mail,
  ChevronRight,
  History,
} from "lucide-react";
import { cn } from "@/lib/utils";

type TabKey = "account" | "audit" | "notifications" | "privacy";

type Translator = ReturnType<typeof getTranslations>;

/** 资料可见性取值：与后端枚举 `privacy.profileVisibility` 一一对应（大写）。 */
const VISIBILITY_OPTIONS = [
  { value: "ALL", labelKey: "visibleAll" },
  { value: "SCHOOL", labelKey: "visibleSchool" },
  { value: "NONE", labelKey: "visibleNone" },
] as const;

export default function SettingsContent({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = getTranslations("Student.settings");
  const [activeTab, setActiveTab] = useState<TabKey>("account");

  const tabs: { key: TabKey; icon: typeof Shield; label: string }[] = [
    { key: "account", icon: Shield, label: t("tabs.account") },
    { key: "audit", icon: History, label: t("tabs.audit") },
    { key: "notifications", icon: Bell, label: t("tabs.notifications") },
    { key: "privacy", icon: Lock, label: t("tabs.privacy") },
  ];

  return (
    <div className="space-y-6">
      <div className="grid gap-6 lg:grid-cols-[220px_1fr]">
        {/* Tab Sidebar */}
        <nav className="flex flex-col gap-1">
          {tabs.map((tab) => {
            const Icon = tab.icon;
            const isActive = activeTab === tab.key;
            return (
              <button
                key={tab.key}
                onClick={() => setActiveTab(tab.key)}
                className={cn(
                  "flex items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium transition-colors",
                  isActive
                    ? "bg-primary text-primary-foreground"
                    : "text-muted-foreground hover:bg-accent hover:text-accent-foreground"
                )}
              >
                <Icon className="size-4 shrink-0" />
                <span>{tab.label}</span>
                <ChevronRight
                  className={cn(
                    "ml-auto size-4 transition-transform",
                    isActive && "translate-x-0.5"
                  )}
                />
              </button>
            );
          })}
        </nav>

        {/* Tab Content */}
        <div className="min-w-0">
          {activeTab === "account" && <AccountSection t={t} identity={identity} />}
          {activeTab === "audit" && (
            <AuditLogViewer
              endpoint="/api/auth/audit/logs"
                title={t("audit.title")}
                description={t("audit.description")}
            />
          )}
          {activeTab === "notifications" && <NotificationSection t={t} />}
          {activeTab === "privacy" && <PrivacySection t={t} />}
        </div>
      </div>
    </div>
  );
}

/* ── Account & Security ── */
function AccountSection({
  t,
  identity,
}: {
  t: Translator;
  identity: AuthenticatedIdentity | null;
}) {
  return (
    <div className="space-y-6">
      <AccountProfileSettings identity={identity} />

      <ChangePasswordCard t={t} />

      <TwoFactorCard t={t} />

      {/* 登录设备：无后端能力（平台不记录设备指纹与会话）。
          原版此处列了 3 条编造设备（MacBook / iPhone / Windows PC）与「3 台设备」计数，
          按「保留外观 + 数据位标注未接入」处理：卡片与外框保留，数据位换成缺口说明。 */}
      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <CardTitle className="flex items-center gap-2 text-base">
              <Monitor className="size-4 text-primary" />
              {t("account.loginDevices")}
            </CardTitle>
            <Badge variant="outline">{t("notIntegrated")}</Badge>
          </div>
        </CardHeader>
        <CardContent>
          <p className="text-sm text-muted-foreground">{t("account.loginDevicesDesc")}</p>
          <p className="mt-2 text-xs text-muted-foreground">
            {t("account.loginDevicesNotIntegrated")}
          </p>
        </CardContent>
      </Card>
    </div>
  );
}

/**
 * 修改密码卡片。
 *
 * <p>版式与原版一致（当前密码 / 新密码 / 确认新密码 + 「保存设置」按钮）。
 * 原版这三个输入框没有 {@code value} / {@code onChange}，按钮也没有 {@code onClick}，
 * 点了不会有任何效果；这里把同一个版式接到真实的 {@code PUT /api/auth/me/password}，
 * 使控件具备真实行为（验收标准：交互控件必须有真实行为）。
 *
 * <p>注意：本卡片与本页上方「账号资料」内的改密块功能重复 —— 这是原版就存在的重复，
 * 为遵守「不改变原有 UI」而原样保留；如需合并成一处请单独提出。
 */
function ChangePasswordCard({ t }: { t: Translator }) {
  const [form, setForm] = useState({
    currentPassword: "",
    newPassword: "",
    confirmPassword: "",
  });
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  function updateField(key: keyof typeof form, value: string) {
    setForm((current) => ({ ...current, [key]: value }));
  }

  async function submit() {
    setMessage("");
    setError("");
    if (!form.currentPassword) {
      setError(t("account.passwordCurrentRequired"));
      return;
    }
    if (!form.newPassword) {
      setError(t("account.passwordNewRequired"));
      return;
    }
    if (form.newPassword.length < 6) {
      setError(t("account.passwordTooShort"));
      return;
    }
    if (form.newPassword !== form.confirmPassword) {
      setError(t("account.passwordMismatch"));
      return;
    }
    setSaving(true);
    try {
      const response = await fetch("/api/auth/me/password", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({
          currentPassword: form.currentPassword,
          newPassword: form.newPassword,
        }),
      });
      const body = await response.json().catch(() => ({ message: t("account.passwordChangeFailed") }));
      if (!response.ok) {
        throw new Error(body.message ?? t("account.passwordChangeFailed"));
      }
      setForm({ currentPassword: "", newPassword: "", confirmPassword: "" });
      setMessage(t("account.passwordChanged"));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("account.passwordChangeFailed"));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <Shield className="size-4 text-primary" />
          {t("account.changePassword")}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="space-y-2">
          <label className="text-sm font-medium" htmlFor="change-password-current">
            {t("account.currentPassword")}
          </label>
          <Input
            id="change-password-current"
            type="password"
            placeholder="••••••••"
            value={form.currentPassword}
            onChange={(event) => updateField("currentPassword", event.target.value)}
          />
        </div>
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="space-y-2">
            <label className="text-sm font-medium" htmlFor="change-password-new">
              {t("account.newPassword")}
            </label>
            <Input
              id="change-password-new"
              type="password"
              placeholder="••••••••"
              value={form.newPassword}
              onChange={(event) => updateField("newPassword", event.target.value)}
            />
          </div>
          <div className="space-y-2">
            <label className="text-sm font-medium" htmlFor="change-password-confirm">
              {t("account.confirmPassword")}
            </label>
            <Input
              id="change-password-confirm"
              type="password"
              placeholder="••••••••"
              value={form.confirmPassword}
              onChange={(event) => updateField("confirmPassword", event.target.value)}
            />
          </div>
        </div>
        {error && <p className="text-sm text-destructive">{error}</p>}
        {message && <p className="text-sm text-emerald-600 dark:text-emerald-400">{message}</p>}
        <Button size="sm" disabled={saving} onClick={() => void submit()}>
          {saving ? t("saving") : t("account.save")}
        </Button>
      </CardContent>
    </Card>
  );
}

/**
 * 两步验证卡（P1-20 收口）。
 *
 * <p>状态机：未开启 →（开启）录入认证器（二维码 + 密钥 + 验证码确认）→ 已开启
 * （备用码只展示一次）→（关闭，需验证码）→ 未开启。外壳沿用原卡片版式
 * （标题 + 徽标 + 描述 + 底部按钮），只把原先禁用的死按钮接到真实接口
 * {@code /api/auth/me/two-factor} 及其 enroll / confirm / disable 子路径；
 * 后端为 TOTP（RFC 6238，±1 步窗口），开启后登录期强制校验。
 *
 * <p>数据口径：剩余备用码取不到时显示「—」而不是 0；启用时间解析失败同样
 * 显示「—」。操作错误原样透出后端 4xx 文案（它们本就是给使用者看的）。
 */
function TwoFactorCard({ t }: { t: Translator }) {
  const [status, setStatus] = useState<TwoFactorStatus | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [enrollment, setEnrollment] = useState<TwoFactorEnrollment | null>(null);
  const [backupCodes, setBackupCodes] = useState<string[] | null>(null);
  const [disabling, setDisabling] = useState(false);
  const [code, setCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError("");
    try {
      const response = await fetch("/api/auth/me/two-factor", {
        cache: "no-store",
        credentials: "include",
      });
      const body: unknown = await response.json().catch(() => null);
      if (!response.ok) {
        const failure =
          body && typeof body === "object" && typeof (body as { message?: unknown }).message === "string"
            ? (body as { message: string }).message
            : t("account.twoFactorOperationFailed");
        throw new Error(failure);
      }
      const parsed = readTwoFactorStatus(body);
      if (!parsed) {
        throw new Error(t("account.twoFactorOperationFailed"));
      }
      setStatus(parsed);
    } catch (caught) {
      setLoadError(caught instanceof Error ? caught.message : t("account.twoFactorOperationFailed"));
    } finally {
      setLoading(false);
    }
    // t 是静态取词函数（命名空间级身份稳定），load 身份稳定，可安全作为 effect 依赖
  }, [t]);

  useEffect(() => {
    // 延迟到下一轮事件循环，避免在 effect 内同步 setState 触发级联渲染（与页面既有写法一致）
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  async function post(path: string, payload?: unknown): Promise<Record<string, unknown>> {
    setBusy(true);
    setError("");
    try {
      const response = await fetch(`/api/auth/me/two-factor${path}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: payload === undefined ? undefined : JSON.stringify(payload),
      });
      const body = (await response.json().catch(() => ({}))) as Record<string, unknown>;
      if (!response.ok) {
        throw new Error(typeof body.message === "string" ? body.message : t("account.twoFactorOperationFailed"));
      }
      return body;
    } finally {
      setBusy(false);
    }
  }

  async function startEnroll() {
    setMessage("");
    setError("");
    try {
      const body = await post("/enroll");
      const secret = typeof body.secret === "string" ? body.secret : "";
      const otpauthUri = typeof body.otpauthUri === "string" ? body.otpauthUri : "";
      if (!secret || !otpauthUri) {
        throw new Error(t("account.twoFactorOperationFailed"));
      }
      setEnrollment({ secret, otpauthUri });
      setCode("");
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : t("account.twoFactorOperationFailed"));
    }
  }

  async function confirmEnroll() {
    if (!/^\d{6}$/.test(code.trim())) {
      setError(t("account.twoFactorCodeInvalid"));
      return;
    }
    setMessage("");
    setError("");
    try {
      const body = await post("/confirm", { code: code.trim() });
      const codes = Array.isArray(body.backupCodes)
        ? body.backupCodes.filter((item): item is string => typeof item === "string")
        : [];
      if (codes.length === 0) {
        throw new Error(t("account.twoFactorOperationFailed"));
      }
      setBackupCodes(codes);
      setEnrollment(null);
      setCode("");
      setStatus({
        enabled: true,
        pending: false,
        enabledAt: typeof body.enabledAt === "string" ? body.enabledAt : null,
        backupCodesRemaining: codes.length,
      });
      setMessage(t("account.twoFactorEnabledMessage"));
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : t("account.twoFactorOperationFailed"));
    }
  }

  async function disable() {
    if (!code.trim()) {
      setError(t("account.twoFactorCodeRequired"));
      return;
    }
    setMessage("");
    setError("");
    try {
      await post("/disable", { code: code.trim() });
      setDisabling(false);
      setCode("");
      setStatus({ enabled: false, pending: false, enabledAt: null, backupCodesRemaining: 0 });
      setMessage(t("account.twoFactorDisabledMessage"));
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : t("account.twoFactorOperationFailed"));
    }
  }

  function cancelFlows() {
    setEnrollment(null);
    setDisabling(false);
    setCode("");
    setError("");
  }

  return (
    <Card>
      <CardHeader>
        <div className="flex items-center justify-between">
          <CardTitle className="flex items-center gap-2 text-base">
            <Smartphone className="size-4 text-primary" />
            {t("account.twoFactor")}
          </CardTitle>
          {status && (
            <Badge variant={status.enabled ? "default" : "outline"}>
              {status.enabled ? t("account.twoFactorEnabledBadge") : t("account.twoFactorDisabledBadge")}
            </Badge>
          )}
        </div>
      </CardHeader>
      <CardContent className="space-y-3">
        <p className="text-sm text-muted-foreground">{t("account.twoFactorDesc")}</p>

        {loading && <p className="text-xs text-muted-foreground">{t("loading")}</p>}

        {!loading && loadError && (
          <PreferenceError message={loadError} retryLabel={t("retry")} onRetry={() => void load()} />
        )}

        {!loading && !loadError && backupCodes && (
          <div className="space-y-3">
            <p className="text-sm font-medium">{t("account.twoFactorBackupTitle")}</p>
            <p className="text-xs text-muted-foreground">{t("account.twoFactorBackupDesc")}</p>
            <div className="grid grid-cols-2 gap-2">
              {backupCodes.map((item) => (
                <code
                  key={item}
                  className="select-all rounded-md border border-border bg-muted px-3 py-1.5 font-mono text-xs tracking-wider"
                >
                  {item.slice(0, 5)}-{item.slice(5)}
                </code>
              ))}
            </div>
            <Button size="sm" onClick={() => setBackupCodes(null)}>
              {t("account.twoFactorBackupSaved")}
            </Button>
          </div>
        )}

        {!loading && !loadError && !backupCodes && enrollment && (
          <div className="space-y-3">
            <p className="text-xs text-muted-foreground">{t("account.twoFactorScanHint")}</p>
            <div className="flex flex-col gap-4 sm:flex-row sm:items-start">
              <div className="w-fit rounded-md border border-border bg-white p-2">
                <QRCode type="svg" value={enrollment.otpauthUri} size={132} bordered={false} errorLevel="M" />
              </div>
              <div className="space-y-1.5">
                <p className="text-xs text-muted-foreground">{t("account.twoFactorSecretHint")}</p>
                <code className="block break-all rounded-md border border-border bg-muted px-3 py-1.5 font-mono text-xs">
                  {enrollment.secret}
                </code>
              </div>
            </div>
            <div className="space-y-2">
              <label className="text-sm font-medium" htmlFor="two-factor-confirm-code">
                {t("account.twoFactorCodeLabel")}
              </label>
              <Input
                id="two-factor-confirm-code"
                value={code}
                onChange={(event) => setCode(event.target.value)}
                placeholder={t("account.twoFactorCodePlaceholder")}
                autoComplete="one-time-code"
                inputMode="numeric"
                maxLength={6}
              />
            </div>
            <div className="flex gap-2">
              <Button size="sm" disabled={busy} onClick={() => void confirmEnroll()}>
                {busy ? t("saving") : t("account.twoFactorConfirm")}
              </Button>
              <Button size="sm" variant="outline" disabled={busy} onClick={cancelFlows}>
                {t("account.twoFactorCancel")}
              </Button>
            </div>
          </div>
        )}

        {!loading && !loadError && !backupCodes && !enrollment && status?.enabled && (
          <div className="space-y-3">
            <div className="space-y-1 text-xs text-muted-foreground">
              {status.enabledAt && (
                <p>{t("account.twoFactorEnabledAt", { time: formatDisplayTime(status.enabledAt) })}</p>
              )}
              <p>{t("account.twoFactorBackupRemaining", { count: status.backupCodesRemaining ?? "—" })}</p>
            </div>
            {!disabling ? (
              <Button
                size="sm"
                variant="outline"
                onClick={() => {
                  setDisabling(true);
                  setCode("");
                  setError("");
                  setMessage("");
                }}
              >
                {t("account.twoFactorDisable")}
              </Button>
            ) : (
              <div className="space-y-2">
                <p className="text-xs text-muted-foreground">{t("account.twoFactorDisableHint")}</p>
                <Input
                  id="two-factor-disable-code"
                  value={code}
                  onChange={(event) => setCode(event.target.value)}
                  placeholder={t("account.twoFactorCodePlaceholder")}
                  autoComplete="one-time-code"
                  maxLength={12}
                />
                <div className="flex gap-2">
                  <Button size="sm" variant="destructive" disabled={busy} onClick={() => void disable()}>
                    {busy ? t("saving") : t("account.twoFactorDisableConfirm")}
                  </Button>
                  <Button size="sm" variant="outline" disabled={busy} onClick={cancelFlows}>
                    {t("account.twoFactorCancel")}
                  </Button>
                </div>
              </div>
            )}
          </div>
        )}

        {!loading && !loadError && !backupCodes && !enrollment && status && !status.enabled && (
          <Button size="sm" disabled={busy} onClick={() => void startEnroll()}>
            {busy ? t("saving") : t("account.twoFactorAction")}
          </Button>
        )}

        {error && <p className="text-sm text-destructive">{error}</p>}
        {message && <p className="text-sm text-emerald-600 dark:text-emerald-400">{message}</p>}
      </CardContent>
    </Card>
  );
}

/** 展示时间：本地时区；解析失败显示「—」，不把非法值伪装成有效时间。 */
function formatDisplayTime(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return "—";
  }
  return date.toLocaleString("zh-CN", { dateStyle: "medium", timeStyle: "short" });
}

/* ── Notification Preferences ── */
function NotificationSection({ t }: { t: Translator }) {
  const { preferences, notIntegrated, loading, saving, error, update, reload } =
    useStudentPreferences();
  const hasData = Object.keys(preferences).length > 0;

  const types = [
    { key: "notify.course", label: t("notifications.courseNotify"), desc: t("notifications.courseNotifyDesc") },
    { key: "notify.experiment", label: t("notifications.experimentNotify"), desc: t("notifications.experimentNotifyDesc") },
    { key: "notify.system", label: t("notifications.systemNotify"), desc: t("notifications.systemNotifyDesc") },
    { key: "notify.approval", label: t("notifications.approvalNotify"), desc: t("notifications.approvalNotifyDesc") },
  ];

  const channels = [
    { key: "channel.email", icon: Mail, label: t("notifications.emailNotify"), desc: t("notifications.emailNotifyDesc") },
    { key: "channel.browser", icon: Monitor, label: t("notifications.browserNotify"), desc: t("notifications.browserNotifyDesc") },
  ];

  if (loading) {
    return (
      <Card>
        <CardContent className="p-0">
          <PreferenceLoading label={t("loading")} />
        </CardContent>
      </Card>
    );
  }

  if (!hasData) {
    return (
      <Card>
        <CardContent className="p-0">
          <PreferenceError
            message={error ?? t("loadFailed")}
            retryLabel={t("retry")}
            onRetry={() => void reload()}
          />
        </CardContent>
      </Card>
    );
  }

  return (
    <div className="space-y-6">
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Bell className="size-4 text-primary" />
            {t("notifications.title")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {types.map((item, i) => (
            <div key={item.key}>
              {i > 0 && <Separator className="mb-4" />}
              <div className="flex items-center justify-between">
                <div className="space-y-0.5">
                  <p className="text-sm font-medium">{item.label}</p>
                  <p className="text-xs text-muted-foreground">{item.desc}</p>
                </div>
                <PreferenceToggle
                  checked={preferences[item.key] === true}
                  label={item.label}
                  onChange={(next) => void update({ [item.key]: next })}
                />
              </div>
            </div>
          ))}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Mail className="size-4 text-primary" />
              {t("notifications.channelsTitle")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {channels.map((item, i) => {
            const Icon = item.icon;
            return (
              <div key={item.key}>
                {i > 0 && <Separator className="mb-4" />}
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <Icon className="size-4 text-muted-foreground" />
                    <div className="space-y-0.5">
                      <p className="text-sm font-medium">{item.label}</p>
                      <p className="text-xs text-muted-foreground">{item.desc}</p>
                    </div>
                  </div>
                  <PreferenceToggle
                    checked={preferences[item.key] === true}
                    label={item.label}
                    onChange={(next) => void update({ [item.key]: next })}
                  />
                </div>
              </div>
            );
          })}
        </CardContent>
      </Card>

      {/*
        原版此处就是「保存设置」按钮。开关本身已是即时落库，按钮做一次全量重提交
        （幂等），保留原版控件的同时让按钮具备真实行为而不是装饰。
      */}
      <Button size="sm" disabled={saving} onClick={() => void update(preferences)}>
        {saving ? t("saving") : t("notifications.save")}
      </Button>

      {error && <p className="text-xs text-destructive">{error}</p>}

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}

/* ── Privacy Settings ── */
function PrivacySection({ t }: { t: Translator }) {
  const { preferences, notIntegrated, loading, saving, error, update, reload } =
    useStudentPreferences();
  const hasData = Object.keys(preferences).length > 0;

  // 取值直接来自后端，前端不写默认值：数据未到位时不预选任何一项
  const rawVisibility = preferences["privacy.profileVisibility"];
  const profileVisibility = typeof rawVisibility === "string" ? rawVisibility : null;

  if (loading) {
    return (
      <Card>
        <CardContent className="p-0">
          <PreferenceLoading label={t("loading")} />
        </CardContent>
      </Card>
    );
  }

  if (!hasData) {
    return (
      <Card>
        <CardContent className="p-0">
          <PreferenceError
            message={error ?? t("loadFailed")}
            retryLabel={t("retry")}
            onRetry={() => void reload()}
          />
        </CardContent>
      </Card>
    );
  }

  return (
    <div className="space-y-6">
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Eye className="size-4 text-primary" />
            {t("privacy.profileVisible")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          <p className="text-sm text-muted-foreground">{t("privacy.profileVisibleDesc")}</p>
          <div className="grid gap-2 sm:grid-cols-3">
            {VISIBILITY_OPTIONS.map((opt) => (
              <button
                key={opt.value}
                type="button"
                // 选中态必须可被辅助技术识别：早期只用 text-primary 这类样式表达，
                // 屏幕阅读器读不出「当前选的是哪一项」。
                aria-pressed={profileVisibility === opt.value}
                onClick={() => void update({ "privacy.profileVisibility": opt.value })}
                className={cn(
                  "rounded-lg border px-4 py-3 text-sm font-medium transition-colors",
                  profileVisibility === opt.value
                    ? "border-primary bg-primary/5 text-primary"
                    : "border-border text-muted-foreground hover:bg-accent"
                )}
              >
                {t(`privacy.${opt.labelKey}`)}
              </button>
            ))}
          </div>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("privacy.learningData")}</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="flex items-center justify-between">
            <p className="text-sm text-muted-foreground">{t("privacy.learningDataDesc")}</p>
            <PreferenceToggle
              size="md"
              checked={preferences["privacy.learningData"] === true}
              label={t("privacy.learningData")}
              onChange={(next) => void update({ "privacy.learningData": next })}
            />
          </div>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("privacy.activityStatus")}</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="flex items-center justify-between">
            <p className="text-sm text-muted-foreground">{t("privacy.activityStatusDesc")}</p>
            <PreferenceToggle
              size="md"
              checked={preferences["privacy.activityStatus"] === true}
              label={t("privacy.activityStatus")}
              onChange={(next) => void update({ "privacy.activityStatus": next })}
            />
          </div>
        </CardContent>
      </Card>

      {/* 原版此处就是「保存设置」按钮，同上：全量重提交，幂等且真实生效。 */}
      <Button size="sm" disabled={saving} onClick={() => void update(preferences)}>
        {saving ? t("saving") : t("privacy.save")}
      </Button>

      {error && <p className="text-xs text-destructive">{error}</p>}

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}
