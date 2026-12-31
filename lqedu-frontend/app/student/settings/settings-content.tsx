"use client";

import { useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Separator } from "@/components/ui/separator";
import { AccountProfileSettings } from "@/components/account/account-profile-settings";
import { AuditLogViewer } from "@/components/account/audit-log-viewer";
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
  CheckCircle2,
} from "lucide-react";
import { cn } from "@/lib/utils";

type TabKey = "account" | "audit" | "notifications" | "privacy";

interface AuditLogEntry {
  id?: string;
  eventType?: string;
  action?: string;
  summary?: string;
  ipAddress?: string;
  clientIp?: string;
  createdAt?: string;
}

function readJsonStorage<T>(key: string, fallback: T): T {
  if (typeof window === "undefined") return fallback;
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return fallback;
    return { ...fallback, ...(JSON.parse(raw) as Partial<T>) };
  } catch {
    return fallback;
  }
}

export default function SettingsContent({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = useTranslations("Student.settings");
  const [activeTab, setActiveTab] = useState<TabKey>("account");

  const tabs: { key: TabKey; icon: typeof Shield; label: string }[] = [
    { key: "account", icon: Shield, label: t("tabs.account") },
    { key: "audit", icon: History, label: "审计日志" },
    { key: "notifications", icon: Bell, label: t("tabs.notifications") },
    { key: "privacy", icon: Lock, label: t("tabs.privacy") },
  ];

  const userKey = identity?.userId || "anonymous";

  return (
    <div className="space-y-6">
      <div className="grid gap-6 lg:grid-cols-[220px_1fr]">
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

        <div className="min-w-0">
          {activeTab === "account" && <AccountSection t={t} identity={identity} />}
          {activeTab === "audit" && (
            <AuditLogViewer
              endpoint="/api/auth/audit/logs"
              title="我的审计日志"
              description="仅显示当前学生账号自己的登录与操作记录。"
            />
          )}
          {activeTab === "notifications" && <NotificationSection t={t} userKey={userKey} />}
          {activeTab === "privacy" && <PrivacySection t={t} userKey={userKey} />}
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
  t: ReturnType<typeof useTranslations>;
  identity: AuthenticatedIdentity | null;
}) {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [savingPwd, setSavingPwd] = useState(false);
  const [pwdMessage, setPwdMessage] = useState<{ type: "ok" | "err"; text: string } | null>(null);
  const [recentLogs, setRecentLogs] = useState<AuditLogEntry[]>([]);
  const [logsLoading, setLogsLoading] = useState(true);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/auth/audit/logs?page=1&pageSize=5", { cache: "no-store" });
        if (res.ok && active) {
          const data = (await res.json()) as { items?: AuditLogEntry[] };
          setRecentLogs(data.items ?? []);
        }
      } finally {
        if (active) setLogsLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, []);

  const handlePasswordSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setPwdMessage(null);
    if (newPassword.length < 6) {
      setPwdMessage({ type: "err", text: "新密码长度不能少于 6 位。" });
      return;
    }
    if (newPassword !== confirmPassword) {
      setPwdMessage({ type: "err", text: "两次输入的新密码不一致。" });
      return;
    }
    setSavingPwd(true);
    try {
      const res = await fetch("/api/auth/me/password", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          currentPassword: currentPassword || undefined,
          newPassword,
        }),
      });
      const body = (await res.json().catch(() => ({}))) as { message?: string };
      if (!res.ok) {
        setPwdMessage({ type: "err", text: body.message || `修改密码失败 (${res.status})` });
        return;
      }
      setPwdMessage({ type: "ok", text: body.message || "密码已修改成功。" });
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
    } catch (err) {
      setPwdMessage({ type: "err", text: err instanceof Error ? err.message : "修改密码失败。" });
    } finally {
      setSavingPwd(false);
    }
  };

  const boundIdps = identity?.externalIdentities ?? [];

  return (
    <div className="space-y-6">
      <AccountProfileSettings identity={identity} />

      {/* Change Password */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Shield className="size-4 text-primary" />
            {t("account.changePassword")}
          </CardTitle>
        </CardHeader>
        <CardContent>
          <form onSubmit={(e) => void handlePasswordSubmit(e)} className="space-y-4">
            {identity?.passwordConfigured !== false && (
              <div className="space-y-2">
                <label className="text-sm font-medium">{t("account.currentPassword")}</label>
                <Input
                  type="password"
                  value={currentPassword}
                  onChange={(e) => setCurrentPassword(e.target.value)}
                  placeholder="请输入当前密码"
                  required
                />
              </div>
            )}
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="space-y-2">
                <label className="text-sm font-medium">{t("account.newPassword")}</label>
                <Input
                  type="password"
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="至少 6 位字符"
                  required
                />
              </div>
              <div className="space-y-2">
                <label className="text-sm font-medium">{t("account.confirmPassword")}</label>
                <Input
                  type="password"
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  placeholder="再次输入新密码"
                  required
                />
              </div>
            </div>
            {pwdMessage && (
              <p
                className={cn(
                  "text-xs",
                  pwdMessage.type === "ok" ? "text-emerald-600 dark:text-emerald-400" : "text-destructive"
                )}
              >
                {pwdMessage.text}
              </p>
            )}
            <Button size="sm" type="submit" disabled={savingPwd}>
              {savingPwd ? "提交中..." : t("account.save")}
            </Button>
          </form>
        </CardContent>
      </Card>

      {/* Bound Third-party Identity Providers */}
      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <CardTitle className="flex items-center gap-2 text-base">
              <Smartphone className="size-4 text-primary" />
              统一身份与第三方认证绑定
            </CardTitle>
            <Badge variant={boundIdps.length > 0 ? "default" : "outline"}>
              {boundIdps.length > 0 ? `已绑定 ${boundIdps.length} 个渠道` : "本地密码认证"}
            </Badge>
          </div>
        </CardHeader>
        <CardContent className="space-y-2.5">
          {boundIdps.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              当前账号尚未绑定飞书 / 学习通 / 今日校园等第三方身份渠道，使用登录页对应入口授权后将自动关联。
            </p>
          ) : (
            boundIdps.map((idp) => (
              <div
                key={idp.id || `${idp.provider}-${idp.externalSubjectId || idp.providerUserId || ""}`}
                className="flex items-center justify-between rounded-lg border px-3 py-2 text-sm"
              >
                <span className="font-medium">{idp.provider}</span>
                <span className="text-xs text-muted-foreground">
                  {idp.externalSubjectId || idp.providerUserId || idp.openId || "已关联"}
                </span>
              </div>
            ))
          )}
        </CardContent>
      </Card>

      {/* Recent Login & Security Events */}
      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <CardTitle className="flex items-center gap-2 text-base">
              <Monitor className="size-4 text-primary" />
              近期登录与安全操作记录
            </CardTitle>
            <Badge variant="secondary">{recentLogs.length} 条记录</Badge>
          </div>
        </CardHeader>
        <CardContent className="space-y-3">
          {logsLoading ? (
            <p className="text-xs text-muted-foreground">正在获取安全审计记录...</p>
          ) : recentLogs.length === 0 ? (
            <p className="text-xs text-muted-foreground">暂无近期登录与安全操作记录</p>
          ) : (
            recentLogs.map((log, i) => (
              <div key={log.id || i}>
                {i > 0 && <Separator className="mb-3" />}
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <p className="text-sm font-medium">{log.summary || log.eventType || log.action || "安全事件"}</p>
                    <p className="text-xs text-muted-foreground">
                      来源 IP：{log.ipAddress || log.clientIp || "内部会话"}
                    </p>
                  </div>
                  <span className="shrink-0 text-xs text-muted-foreground">
                    {log.createdAt ? new Date(log.createdAt).toLocaleString("zh-CN") : "-"}
                  </span>
                </div>
              </div>
            ))
          )}
        </CardContent>
      </Card>
    </div>
  );
}

/* ── Notification Preferences ── */
function NotificationSection({
  t,
  userKey,
}: {
  t: ReturnType<typeof useTranslations>;
  userKey: string;
}) {
  const storageKey = `lqedu_student_notify_prefs_${userKey}`;
  const [prefs, setPrefs] = useState(() =>
    readJsonStorage(storageKey, {
      course: true,
      experiment: true,
      system: true,
      approval: true,
      email: false,
      browser: true,
    })
  );
  const [saved, setSaved] = useState(false);

  const toggle = (key: keyof typeof prefs) => {
    setPrefs((prev) => ({ ...prev, [key]: !prev[key] }));
    setSaved(false);
  };

  const handleSave = () => {
    if (typeof window !== "undefined") {
      localStorage.setItem(storageKey, JSON.stringify(prefs));
    }
    setSaved(true);
  };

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
          {[
            { key: "course" as const, label: t("notifications.courseNotify"), desc: t("notifications.courseNotifyDesc") },
            { key: "experiment" as const, label: t("notifications.experimentNotify"), desc: t("notifications.experimentNotifyDesc") },
            { key: "system" as const, label: t("notifications.systemNotify"), desc: t("notifications.systemNotifyDesc") },
            { key: "approval" as const, label: t("notifications.approvalNotify"), desc: t("notifications.approvalNotifyDesc") },
          ].map((item, i) => (
            <div key={item.key}>
              {i > 0 && <Separator className="mb-4" />}
              <div className="flex items-center justify-between">
                <div className="space-y-0.5">
                  <p className="text-sm font-medium">{item.label}</p>
                  <p className="text-xs text-muted-foreground">{item.desc}</p>
                </div>
                <ToggleSwitch enabled={prefs[item.key]} onToggle={() => toggle(item.key)} />
              </div>
            </div>
          ))}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Mail className="size-4 text-primary" />
            通知方式
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-3">
              <Mail className="size-4 text-muted-foreground" />
              <div className="space-y-0.5">
                <p className="text-sm font-medium">{t("notifications.emailNotify")}</p>
                <p className="text-xs text-muted-foreground">{t("notifications.emailNotifyDesc")}</p>
              </div>
            </div>
            <ToggleSwitch enabled={prefs.email} onToggle={() => toggle("email")} />
          </div>
          <Separator />
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-3">
              <Monitor className="size-4 text-muted-foreground" />
              <div className="space-y-0.5">
                <p className="text-sm font-medium">{t("notifications.browserNotify")}</p>
                <p className="text-xs text-muted-foreground">{t("notifications.browserNotifyDesc")}</p>
              </div>
            </div>
            <ToggleSwitch enabled={prefs.browser} onToggle={() => toggle("browser")} />
          </div>
        </CardContent>
      </Card>

      <div className="flex items-center gap-3">
        <Button size="sm" onClick={handleSave}>
          {t("notifications.save")}
        </Button>
        {saved && (
          <span className="flex items-center gap-1 text-xs text-emerald-600 dark:text-emerald-400">
            <CheckCircle2 className="size-3.5" /> 通知偏好已保存
          </span>
        )}
      </div>
    </div>
  );
}

/* ── Privacy Settings ── */
function PrivacySection({
  t,
  userKey,
}: {
  t: ReturnType<typeof useTranslations>;
  userKey: string;
}) {
  const storageKey = `lqedu_student_privacy_prefs_${userKey}`;
  const [prefs, setPrefs] = useState(() =>
    readJsonStorage(storageKey, {
      profileVisible: "school" as "all" | "school" | "none",
      learningData: true,
      activityStatus: true,
    })
  );
  const [saved, setSaved] = useState(false);

  const handleSave = () => {
    if (typeof window !== "undefined") {
      localStorage.setItem(storageKey, JSON.stringify(prefs));
    }
    setSaved(true);
  };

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
            {[
              { key: "all" as const, label: t("privacy.visibleAll") },
              { key: "school" as const, label: t("privacy.visibleSchool") },
              { key: "none" as const, label: t("privacy.visibleNone") },
            ].map((opt) => (
              <button
                key={opt.key}
                onClick={() => {
                  setPrefs((prev) => ({ ...prev, profileVisible: opt.key }));
                  setSaved(false);
                }}
                className={cn(
                  "rounded-lg border px-4 py-3 text-sm font-medium transition-colors",
                  prefs.profileVisible === opt.key
                    ? "border-primary bg-primary/5 text-primary"
                    : "border-border text-muted-foreground hover:bg-accent"
                )}
              >
                {opt.label}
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
            <ToggleSwitch
              enabled={prefs.learningData}
              onToggle={() => {
                setPrefs((prev) => ({ ...prev, learningData: !prev.learningData }));
                setSaved(false);
              }}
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
            <ToggleSwitch
              enabled={prefs.activityStatus}
              onToggle={() => {
                setPrefs((prev) => ({ ...prev, activityStatus: !prev.activityStatus }));
                setSaved(false);
              }}
            />
          </div>
        </CardContent>
      </Card>

      <div className="flex items-center gap-3">
        <Button size="sm" onClick={handleSave}>
          {t("privacy.save")}
        </Button>
        {saved && (
          <span className="flex items-center gap-1 text-xs text-emerald-600 dark:text-emerald-400">
            <CheckCircle2 className="size-3.5" /> 隐私偏好已保存
          </span>
        )}
      </div>
    </div>
  );
}

/* ── Simple Toggle Switch ── */
function ToggleSwitch({ enabled, onToggle }: { enabled: boolean; onToggle: () => void }) {
  return (
    <button
      onClick={onToggle}
      className={cn(
        "relative inline-flex h-6 w-11 shrink-0 cursor-pointer items-center rounded-full border-2 border-transparent transition-colors",
        enabled ? "bg-primary" : "bg-muted-foreground/20"
      )}
      role="switch"
      aria-checked={enabled}
    >
      <span
        className={cn(
          "pointer-events-none inline-block size-5 rounded-full bg-white shadow-sm transition-transform",
          enabled ? "translate-x-5" : "translate-x-0"
        )}
      />
    </button>
  );
}
