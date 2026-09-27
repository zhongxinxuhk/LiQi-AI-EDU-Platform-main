"use client";

import { useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Separator } from "@/components/ui/separator";
import { AccountProfileSettings } from "@/components/account/account-profile-settings";
import { AuditLogViewer } from "@/components/account/audit-log-viewer";
import { PreferenceToggle } from "@/components/student/preference-toggle";
import {
  NotIntegratedNote,
  PreferenceError,
  PreferenceLoading,
  SavingHint,
} from "@/components/student/preference-feedback";
import { useStudentPreferences } from "@/lib/student/preferences";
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

type Translator = ReturnType<typeof useTranslations>;

/** 资料可见性取值：与后端枚举 `privacy.profileVisibility` 一一对应（大写）。 */
const VISIBILITY_OPTIONS = [
  { value: "ALL", labelKey: "visibleAll" },
  { value: "SCHOOL", labelKey: "visibleSchool" },
  { value: "NONE", labelKey: "visibleNone" },
] as const;

export default function SettingsContent({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = useTranslations("Student.settings");
  const [activeTab, setActiveTab] = useState<TabKey>("account");

  const tabs: { key: TabKey; icon: typeof Shield; label: string }[] = [
    { key: "account", icon: Shield, label: t("tabs.account") },
    { key: "audit", icon: History, label: "审计日志" },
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
              title="我的审计日志"
              description="仅显示当前学生账号自己的登录与操作记录。"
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
      {/*
        账号资料与「修改登录密码」由 AccountProfileSettings 提供，且已接真实接口
        （PUT /api/auth/me/password）。这里不再放第二个改密表单 —— 原先那份是
        三个没有 onXxx 的输入框 + 一个没有回调的按钮，点了不会有任何效果。
      */}
      <AccountProfileSettings identity={identity} />

      {/* 两步验证：无后端能力，显式标注未接入，按钮禁用而不是假装能开 */}
      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <CardTitle className="flex items-center gap-2 text-base">
              <Smartphone className="size-4 text-primary" />
              {t("account.twoFactor")}
            </CardTitle>
            <Badge variant="outline">{t("notIntegrated")}</Badge>
          </div>
        </CardHeader>
        <CardContent className="space-y-3">
          <p className="text-sm text-muted-foreground">{t("account.twoFactorDesc")}</p>
          <p className="text-xs text-muted-foreground">{t("account.twoFactorNotIntegrated")}</p>
          <Button
            variant="outline"
            size="sm"
            disabled
            title={t("account.twoFactorNotIntegrated")}
          >
            {t("account.twoFactorAction")}
          </Button>
        </CardContent>
      </Card>

      {/* 登录设备：原先列了 3 条编造设备（MacBook / iPhone / Windows PC）+「3 台设备」计数，已删除 */}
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
      <div className="flex items-center justify-between gap-2">
        <p className="text-xs text-muted-foreground">{t("notifications.autoSave")}</p>
        <SavingHint saving={saving} label={t("saving")} />
      </div>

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
            通知方式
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
      <div className="flex items-center justify-between gap-2">
        <p className="text-xs text-muted-foreground">{t("privacy.autoSave")}</p>
        <SavingHint saving={saving} label={t("saving")} />
      </div>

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

      {error && <p className="text-xs text-destructive">{error}</p>}

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}
