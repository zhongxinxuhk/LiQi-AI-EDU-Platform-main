"use client";

import { useState } from "react";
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
} from "lucide-react";
import { cn } from "@/lib/utils";

type TabKey = "account" | "audit" | "notifications" | "privacy";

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
function AccountSection({ t, identity }: { t: ReturnType<typeof useTranslations>; identity: AuthenticatedIdentity | null }) {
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
        <CardContent className="space-y-4">
          <div className="space-y-2">
            <label className="text-sm font-medium">{t("account.currentPassword")}</label>
            <Input type="password" placeholder="••••••••" />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-2">
              <label className="text-sm font-medium">{t("account.newPassword")}</label>
              <Input type="password" placeholder="••••••••" />
            </div>
            <div className="space-y-2">
              <label className="text-sm font-medium">{t("account.confirmPassword")}</label>
              <Input type="password" placeholder="••••••••" />
            </div>
          </div>
          <Button size="sm">{t("account.save")}</Button>
        </CardContent>
      </Card>

      {/* Two-Factor Auth */}
      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <CardTitle className="flex items-center gap-2 text-base">
              <Smartphone className="size-4 text-primary" />
              {t("account.twoFactor")}
            </CardTitle>
            <Badge variant="outline">未开启</Badge>
          </div>
        </CardHeader>
        <CardContent>
          <p className="text-sm text-muted-foreground">{t("account.twoFactorDesc")}</p>
          <Button variant="outline" size="sm" className="mt-4">开启两步验证</Button>
        </CardContent>
      </Card>

      {/* Login Devices */}
      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <CardTitle className="flex items-center gap-2 text-base">
              <Monitor className="size-4 text-primary" />
              {t("account.loginDevices")}
            </CardTitle>
            <Badge variant="secondary">3 {t("account.deviceCount")}</Badge>
          </div>
        </CardHeader>
        <CardContent className="space-y-3">
          {[
            { device: "MacBook Pro · Chrome", location: "北京 · 当前设备", time: "现在在线" },
            { device: "iPhone 15 · Safari", location: "北京 · 朝阳区", time: "2 小时前" },
            { device: "Windows PC · Edge", location: "北京 · 海淀区", time: "昨天" },
          ].map((d, i) => (
            <div key={i}>
              {i > 0 && <Separator className="mb-3" />}
              <div className="flex items-center justify-between">
                <div>
                  <p className="text-sm font-medium">{d.device}</p>
                  <p className="text-xs text-muted-foreground">{d.location}</p>
                </div>
                <span className="text-xs text-muted-foreground">{d.time}</span>
              </div>
            </div>
          ))}
        </CardContent>
      </Card>
    </div>
  );
}

/* ── Notification Preferences ── */
function NotificationSection({ t }: { t: ReturnType<typeof useTranslations> }) {
  const [prefs, setPrefs] = useState({
    course: true,
    experiment: true,
    system: true,
    approval: true,
    email: false,
    browser: true,
  });

  const toggle = (key: keyof typeof prefs) => {
    setPrefs((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  return (
    <div className="space-y-6">
      {/* Notification Types */}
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

      {/* Delivery Methods */}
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

      <Button size="sm">{t("notifications.save")}</Button>
    </div>
  );
}

/* ── Privacy Settings ── */
function PrivacySection({ t }: { t: ReturnType<typeof useTranslations> }) {
  const [profileVisible, setProfileVisible] = useState<"all" | "school" | "none">("school");
  const [learningData, setLearningData] = useState(true);
  const [activityStatus, setActivityStatus] = useState(true);

  return (
    <div className="space-y-6">
      {/* Profile Visibility */}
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
                onClick={() => setProfileVisible(opt.key)}
                className={cn(
                  "rounded-lg border px-4 py-3 text-sm font-medium transition-colors",
                  profileVisible === opt.key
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

      {/* Learning Data */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("privacy.learningData")}</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="flex items-center justify-between">
            <p className="text-sm text-muted-foreground">{t("privacy.learningDataDesc")}</p>
            <ToggleSwitch enabled={learningData} onToggle={() => setLearningData(!learningData)} />
          </div>
        </CardContent>
      </Card>

      {/* Activity Status */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("privacy.activityStatus")}</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="flex items-center justify-between">
            <p className="text-sm text-muted-foreground">{t("privacy.activityStatusDesc")}</p>
            <ToggleSwitch enabled={activityStatus} onToggle={() => setActivityStatus(!activityStatus)} />
          </div>
        </CardContent>
      </Card>

      <Button size="sm">{t("privacy.save")}</Button>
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
