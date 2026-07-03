"use client";

import { useState, useRef } from "react";
import { useTranslations } from "next-intl";
import { useRouter } from "@/i18n/navigation";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
  SheetDescription,
} from "@/components/ui/sheet";
import { Badge } from "@/components/ui/badge";
import { ThemeToggle } from "@/components/theme-toggle";
import { LocaleSwitcher } from "@/components/locale-switcher";
import { logoutAndRedirect } from "@/lib/auth/logout-client";
import {
  Settings,
  RefreshCw,
  LogOut,
  ChevronDown,
  Building2,
  GraduationCap,
  Check,
  ChevronRight,
  Shield,
  Bell,
  Clock,
  ArrowRight,
} from "lucide-react";
import { cn } from "@/lib/utils";

/* ── Recent messages preview data ── */
const RECENT_MESSAGES = [
  { id: "1", title: "GPU 资源计费扣款通知", categoryLabel: "账户资金消息", time: "10分钟前", unread: true },
  { id: "2", title: "深度学习课程新增实验任务", categoryLabel: "课程消息", time: "30分钟前", unread: true },
  { id: "3", title: "账号异地登录安全提醒", categoryLabel: "安全消息", time: "1小时前", unread: true },
  { id: "4", title: "实验环境 JupyterLab 连接超时", categoryLabel: "异常通知", time: "2小时前", unread: true },
  { id: "5", title: "Python 机器学习作业截止提醒", categoryLabel: "课程消息", time: "3小时前", unread: true },
];

const UNREAD_COUNT = RECENT_MESSAGES.filter((m) => m.unread).length;

/* ── Role data ── */
const ROLES = [
  {
    id: "student",
    label: "学生",
    unit: "人工智能学院",
    detail: "2024级 · 计算机科学与技术",
    icon: GraduationCap,
    color: "text-blue-500",
    bg: "bg-blue-50 dark:bg-blue-950/40",
    border: "border-blue-200 dark:border-blue-800",
  },
  {
    id: "teacher",
    label: "教师",
    unit: "计算机科学与技术学院",
    detail: "讲师 · 硕士生导师",
    icon: Building2,
    color: "text-emerald-500",
    bg: "bg-emerald-50 dark:bg-emerald-950/40",
    border: "border-emerald-200 dark:border-emerald-800",
  },
  {
    id: "admin",
    label: "管理员",
    unit: "系统管理",
    detail: "平台运维 · 超级管理员",
    icon: Shield,
    color: "text-purple-500",
    bg: "bg-purple-50 dark:bg-purple-950/40",
    border: "border-purple-200 dark:border-purple-800",
  },
] as const;

export function StudentHeader() {
  const t = useTranslations("Student");
  const router = useRouter();
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [currentRole, setCurrentRole] = useState("student");
  const [bellOpen, setBellOpen] = useState(false);
  const bellTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const activeRole = ROLES.find((r) => r.id === currentRole) ?? ROLES[0];

  const handleBellEnter = () => {
    if (bellTimerRef.current) clearTimeout(bellTimerRef.current);
    setBellOpen(true);
  };

  const handleBellLeave = () => {
    bellTimerRef.current = setTimeout(() => setBellOpen(false), 200);
  };

  return (
    <>
      <header className="student-header flex h-14 shrink-0 items-center justify-between border-b bg-card/80 px-5 backdrop-blur-sm">
        {/* ── Left ── */}
        <div className="flex items-center gap-2 text-sm text-muted-foreground">
          <span className="hidden font-medium text-foreground sm:inline">北京大学</span>
          <ChevronRight className="hidden size-3.5 sm:block" />
          <span className="hidden sm:inline">{activeRole.unit}</span>
        </div>

        {/* ── Right ── */}
        <div className="flex items-center gap-0.5">
          <LocaleSwitcher />
          <ThemeToggle />

          {/* ── Bell Notification ── */}
          <DropdownMenu open={bellOpen} onOpenChange={setBellOpen}>
            <DropdownMenuTrigger
              className="relative ml-1 flex size-8 items-center justify-center rounded-lg transition-colors hover:bg-accent focus:outline-none"
              onMouseEnter={handleBellEnter}
              onMouseLeave={handleBellLeave}
              onClick={() => router.push("/student/notifications")}
            >
              <Bell className="size-4.5 text-muted-foreground" />
              {UNREAD_COUNT > 0 && (
                <span className="absolute -top-0.5 -right-0.5 flex size-4.5 items-center justify-center rounded-full bg-red-500 text-[10px] font-bold text-white">
                  {UNREAD_COUNT}
                </span>
              )}
            </DropdownMenuTrigger>
            <DropdownMenuContent
              align="end"
              className="w-80 p-0"
              onMouseEnter={handleBellEnter}
              onMouseLeave={handleBellLeave}
            >
              {/* Header */}
              <div className="flex items-center justify-between border-b px-4 py-2.5">
                <span className="text-sm font-semibold">最近消息</span>
                <button
                  className="flex items-center gap-1 text-xs text-primary hover:underline"
                  onClick={() => router.push("/student/notifications")}
                >
                  查看全部
                  <ArrowRight className="size-3" />
                </button>
              </div>

              {/* Message List */}
              <div className="max-h-72 overflow-y-auto">
                {RECENT_MESSAGES.map((msg) => (
                  <div
                    key={msg.id}
                    className={cn(
                      "flex items-start gap-3 border-b px-4 py-3 transition-colors last:border-0 hover:bg-accent/50",
                      msg.unread && "bg-primary/[0.03]"
                    )}
                  >
                    <div
                      className={cn(
                        "mt-1.5 size-2 shrink-0 rounded-full",
                        msg.unread ? "bg-red-500" : "bg-muted-foreground/20"
                      )}
                    />
                    <div className="flex-1 min-w-0">
                      <p
                        className={cn(
                          "text-xs leading-relaxed",
                          msg.unread ? "font-medium text-foreground" : "text-muted-foreground"
                        )}
                      >
                        {msg.title}
                      </p>
                      <div className="mt-1 flex items-center gap-2">
                        <Clock className="size-3 text-muted-foreground/60" />
                        <span className="text-[11px] text-muted-foreground/60">{msg.time}</span>
                        <Badge variant="outline" className="text-[10px] px-1 py-0">
                          {msg.categoryLabel}
                        </Badge>
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </DropdownMenuContent>
          </DropdownMenu>

          {/* ── User Menu ── */}
          <DropdownMenu>
            <DropdownMenuTrigger className="ml-1 flex items-center gap-2 rounded-lg px-2 py-1.5 transition-colors hover:bg-accent focus:outline-none">
              <Avatar className="size-7">
                <AvatarImage src="/avatar-placeholder.png" alt="Student" />
                <AvatarFallback className="bg-primary/10 text-xs font-medium text-primary">
                  张
                </AvatarFallback>
              </Avatar>
              <span className="hidden text-sm font-medium sm:inline">张明远</span>
              <ChevronDown className="size-3.5 text-muted-foreground" />
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="w-56">
              <div className="px-2 pb-2">
                <p className="text-sm font-medium">张明远</p>
                <p className="text-[11px] text-muted-foreground">2024010001 · {activeRole.unit}</p>
              </div>
              <DropdownMenuSeparator />
              <div className="px-2 py-1.5">
                <div className="flex items-center gap-2">
                  <activeRole.icon className={cn("size-4", activeRole.color)} />
                  <div className="flex-1">
                    <p className="text-xs font-medium">{activeRole.label}</p>
                    <p className="text-[11px] text-muted-foreground">{activeRole.unit}</p>
                  </div>
                  <Badge variant="secondary" className="text-[10px]">当前</Badge>
                </div>
              </div>
              <DropdownMenuSeparator />
              <DropdownMenuItem
                className="gap-2"
                onSelect={(e) => {
                  e.preventDefault();
                  setSwitcherOpen(true);
                }}
              >
                <RefreshCw className="size-4" />
                <span className="flex-1">{t("header.switchRole")}</span>
                <ChevronRight className="size-3.5 text-muted-foreground" />
              </DropdownMenuItem>
              <DropdownMenuItem
                className="gap-2"
                onClick={() => router.push("/student/settings")}
              >
                <Settings className="size-4" />
                {t("header.settings")}
              </DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem
                className="gap-2 text-destructive focus:text-destructive"
                onSelect={(event) => {
                  event.preventDefault();
                  void logoutAndRedirect(router);
                }}
              >
                <LogOut className="size-4" />
                {t("header.logout")}
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      </header>

      {/* ── Switch Role Sheet ── */}
      <Sheet open={switcherOpen} onOpenChange={setSwitcherOpen}>
        <SheetContent side="right" className="w-full sm:max-w-md">
          <SheetHeader>
            <div className="flex items-center gap-2">
              <RefreshCw className="size-5 shrink-0 text-primary" />
              <SheetTitle>{t("header.switchRole")}</SheetTitle>
            </div>
            <SheetDescription>
              选择您要进入的身份和单位，切换后将跳转到对应的工作空间。
            </SheetDescription>
          </SheetHeader>

          <div className="flex-1 space-y-3 overflow-y-auto px-4">
            <div className="rounded-lg border bg-muted/30 p-3">
              <p className="mb-1 text-xs font-medium text-muted-foreground">所属单位</p>
              <div className="flex items-center gap-2">
                <Building2 className="size-4 text-primary" />
                <span className="text-sm font-medium">北京大学</span>
              </div>
            </div>

            <p className="text-xs font-medium text-muted-foreground pt-2">选择角色</p>
            {ROLES.map((role) => {
              const Icon = role.icon;
              const isActive = currentRole === role.id;
              return (
                <button
                  key={role.id}
                  onClick={() => {
                    setCurrentRole(role.id);
                    setSwitcherOpen(false);
                  }}
                  className={cn(
                    "group w-full rounded-xl border-2 p-4 text-left transition-all",
                    isActive
                      ? `${role.border} ${role.bg} shadow-sm`
                      : "border-border hover:border-primary/30 hover:bg-accent/50"
                  )}
                >
                  <div className="flex items-start gap-3">
                    <div
                      className={cn(
                        "flex size-10 shrink-0 items-center justify-center rounded-lg transition-transform group-hover:scale-105",
                        isActive ? role.bg : "bg-muted"
                      )}
                    >
                      <Icon className={cn("size-5", isActive ? role.color : "text-muted-foreground")} />
                    </div>
                    <div className="flex-1 min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="text-sm font-semibold">{role.label}</span>
                        {isActive && (
                          <Badge variant="default" className="text-[10px] px-1.5 py-0">
                            <Check className="mr-0.5 size-3" />
                            当前
                          </Badge>
                        )}
                      </div>
                      <p className="mt-0.5 text-xs text-muted-foreground">{role.unit}</p>
                      <p className="mt-0.5 text-[11px] text-muted-foreground/70">{role.detail}</p>
                    </div>
                    {!isActive && (
                      <span className="mt-2 text-xs text-primary opacity-0 transition-opacity group-hover:opacity-100">
                        切换
                      </span>
                    )}
                  </div>
                </button>
              );
            })}

            <div className="flex items-start gap-2 rounded-lg bg-blue-50/50 p-3 dark:bg-blue-950/20">
              <div className="mt-0.5 size-1.5 shrink-0 rounded-full bg-blue-500" />
              <p className="text-xs text-muted-foreground">
                切换角色后将进入对应身份的工作空间。不同角色拥有不同的功能权限和数据视图。
              </p>
            </div>
          </div>
        </SheetContent>
      </Sheet>
    </>
  );
}
