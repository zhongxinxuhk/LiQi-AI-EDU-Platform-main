"use client";

import { useState, useRef, useEffect } from "react";
import { useTranslations } from "@/lib/static-translations";
import { useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Badge } from "@/components/ui/badge";
import { ThemeToggle } from "@/components/theme-toggle";
import { logoutAndRedirect } from "@/lib/auth/logout-client";
import { LogoutOverlay } from "@/components/auth/logout-overlay";
import { ROLE_OPTIONS, RoleSwitcherSheet } from "@/components/layouts/role-switcher-sheet";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import {
  formatIdentityLine,
  formatUnitBreadcrumb,
  getActiveIdentityOption,
  getDisplayName,
  getInitial,
} from "@/lib/auth/user-display";
import {
  Settings,
  RefreshCw,
  LogOut,
  ChevronDown,
  ChevronRight,
  Bell,
  Clock,
  ArrowRight,
} from "lucide-react";
import { cn } from "@/lib/utils";

interface HeaderNotificationItem {
  id: string;
  title: string;
  categoryLabel: string;
  createdAt: string;
  read?: boolean;
}

function formatShortTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  const diffMin = Math.floor((Date.now() - date.getTime()) / 60000);
  if (diffMin < 1) return "刚刚";
  if (diffMin < 60) return `${diffMin} 分钟前`;
  const diffHour = Math.floor(diffMin / 60);
  if (diffHour < 24) return `${diffHour} 小时前`;
  return date.toLocaleDateString("zh-CN", { month: "2-digit", day: "2-digit" });
}

export function StudentHeader({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = useTranslations("Student");
  const router = useRouter();
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [bellOpen, setBellOpen] = useState(false);
  const [loggingOut, setLoggingOut] = useState(false);
  const [recentMessages, setRecentMessages] = useState<HeaderNotificationItem[]>([]);
  const bellTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const activeRole = ROLE_OPTIONS.student;
  const ActiveRoleIcon = activeRole.icon;
  const displayName = getDisplayName(identity);
  const initial = getInitial(identity);
  const activeIdentity = getActiveIdentityOption(identity);
  const breadcrumb = formatUnitBreadcrumb(activeIdentity);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/student/notifications", { cache: "no-store" });
        if (!res.ok) return;
        const data = (await res.json()) as { items?: HeaderNotificationItem[] };
        if (active && Array.isArray(data.items)) {
          setRecentMessages(data.items.slice(0, 6));
        }
      } catch {
        // 忽略顶部徽标拉取异常
      }
    })();
    return () => {
      active = false;
    };
  }, []);

  const unreadCount = recentMessages.filter((m) => !m.read).length;

  const handleBellEnter = () => {
    if (bellTimerRef.current) clearTimeout(bellTimerRef.current);
    setBellOpen(true);
  };

  const handleBellLeave = () => {
    bellTimerRef.current = setTimeout(() => setBellOpen(false), 200);
  };

  return (
    <>
      <header className="console-header student-header flex h-14 shrink-0 items-center justify-between border-b px-5 backdrop-blur-xl">
        {/* ── Left ── */}
        <div className="flex items-center gap-2 text-sm text-muted-foreground">
          <span className="hidden rounded-full border border-border/70 bg-background/50 px-2.5 py-1 text-xs font-medium text-foreground sm:inline">{breadcrumb.school}</span>
          <ChevronRight className="hidden size-3.5 sm:block" />
          <span className="hidden rounded-full border border-primary/20 bg-primary/10 px-2.5 py-1 text-xs font-medium text-primary sm:inline">{breadcrumb.unit}</span>
        </div>

        {/* ── Right ── */}
        <div className="flex items-center gap-0.5">
          <ThemeToggle />

          {/* ── Bell Notification ── */}
          <DropdownMenu open={bellOpen} onOpenChange={setBellOpen}>
            <DropdownMenuTrigger
              className="relative ml-1 flex size-8 items-center justify-center rounded-lg transition-colors hover:bg-accent focus:outline-none"
              onMouseEnter={handleBellEnter}
              onMouseLeave={handleBellLeave}
              onClick={() => {
                beginNavigationFeedback("student-notifications");
                router.push("/student/notifications");
              }}
            >
              <Bell className="size-4.5 text-muted-foreground" />
              {unreadCount > 0 && (
                <span className="absolute -top-0.5 -right-0.5 flex size-4.5 items-center justify-center rounded-full bg-red-500 text-[10px] font-bold text-white">
                  {unreadCount > 99 ? "99+" : unreadCount}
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
                  onClick={() => {
                    beginNavigationFeedback("student-notifications");
                    router.push("/student/notifications");
                  }}
                >
                  查看全部
                  <ArrowRight className="size-3" />
                </button>
              </div>

              {/* Message List */}
              <div className="max-h-72 overflow-y-auto">
                {recentMessages.length === 0 ? (
                  <div className="px-4 py-6 text-center text-xs text-muted-foreground">暂无最新通知</div>
                ) : (
                  recentMessages.map((msg) => (
                    <div
                      key={msg.id}
                      onClick={() => {
                        setBellOpen(false);
                        beginNavigationFeedback("student-notification-detail");
                        router.push(`/student/notifications/${encodeURIComponent(msg.id)}`);
                      }}
                      className={cn(
                        "flex cursor-pointer items-start gap-3 border-b px-4 py-3 transition-colors last:border-0 hover:bg-accent/50",
                        !msg.read && "bg-primary/[0.03]"
                      )}
                    >
                      <div
                        className={cn(
                          "mt-1.5 size-2 shrink-0 rounded-full",
                          !msg.read ? "bg-red-500" : "bg-muted-foreground/20"
                        )}
                      />
                      <div className="flex-1 min-w-0">
                        <p
                          className={cn(
                            "text-xs leading-relaxed",
                            !msg.read ? "font-medium text-foreground" : "text-muted-foreground"
                          )}
                        >
                          {msg.title}
                        </p>
                        <div className="mt-1 flex items-center gap-2">
                          <Clock className="size-3 text-muted-foreground/60" />
                          <span className="text-[11px] text-muted-foreground/60">
                            {formatShortTime(msg.createdAt)}
                          </span>
                          <Badge variant="outline" className="text-[10px] px-1 py-0">
                            {msg.categoryLabel}
                          </Badge>
                        </div>
                      </div>
                    </div>
                  ))
                )}
              </div>
            </DropdownMenuContent>
          </DropdownMenu>

          {/* ── User Menu ── */}
          <DropdownMenu>
            <DropdownMenuTrigger className="ml-1 flex items-center gap-2 rounded-lg px-2 py-1.5 transition-colors hover:bg-accent focus:outline-none">
              <Avatar className="size-7">
                <AvatarImage src={identity?.profile?.avatarUrl ?? ""} alt={displayName} />
                <AvatarFallback className="bg-primary/10 text-xs font-medium text-primary">
                  {initial}
                </AvatarFallback>
              </Avatar>
              <span className="hidden text-sm font-medium sm:inline">{displayName}</span>
              <ChevronDown className="size-3.5 text-muted-foreground" />
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="w-56">
              <div className="px-2 pb-2">
                <p className="text-sm font-medium">{displayName}</p>
                <p className="text-[11px] text-muted-foreground">{formatIdentityLine(activeIdentity)}</p>
              </div>
              <DropdownMenuSeparator />
              <div className="px-2 py-1.5">
                <div className="flex items-center gap-2">
                  <ActiveRoleIcon className={cn("size-4", activeRole.color)} />
                  <div className="flex-1">
                    <p className="text-xs font-medium">{activeRole.label}</p>
                    <p className="text-[11px] text-muted-foreground">{breadcrumb.unit}</p>
                  </div>
                  <Badge variant="secondary" className="text-[10px]">当前</Badge>
                </div>
              </div>
              <DropdownMenuSeparator />
              <DropdownMenuItem
                className="gap-2"
                onClick={() => {
                  setSwitcherOpen(true);
                }}
              >
                <RefreshCw className="size-4" />
                <span className="flex-1">{t("header.switchRole")}</span>
                <ChevronRight className="size-3.5 text-muted-foreground" />
              </DropdownMenuItem>
              <DropdownMenuItem
                className="gap-2"
                onClick={() => {
                  beginNavigationFeedback("student-settings");
                  router.push("/student/settings");
                }}
              >
                <Settings className="size-4" />
                {t("header.settings")}
              </DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem
                className="gap-2 text-destructive focus:text-destructive"
                onClick={() => {
                  setLoggingOut(true);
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

      <RoleSwitcherSheet
        open={switcherOpen}
        onOpenChange={setSwitcherOpen}
        currentRole="student"
        identity={identity}
      />
      <LogoutOverlay show={loggingOut} />
    </>
  );
}
