"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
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
  Loader2,
  LogOut,
  ChevronDown,
  ChevronRight,
  Bell,
  Clock,
  ArrowRight,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { formatRelativeTime } from "@/lib/relative-time";
import {
  NOTIFICATION_CATEGORY_LABEL_KEYS,
  resolveNotificationCategory,
} from "@/lib/student-notifications";

interface NotificationPreviewItem {
  id: string;
  type: string;
  title: string;
  unread: boolean;
  createdAt?: string | null;
}

const PREVIEW_SIZE = 5;

export function StudentHeader({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = getTranslations("Student");
  const tRole = getTranslations("Common.roleSwitcher");
  const tNotif = getTranslations("Student.notifications");
  const router = useRouter();
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [bellOpen, setBellOpen] = useState(false);
  const [loggingOut, setLoggingOut] = useState(false);
  const [messages, setMessages] = useState<NotificationPreviewItem[]>([]);
  const [messagesLoading, setMessagesLoading] = useState(false);
  const [messagesError, setMessagesError] = useState("");
  const [unreadCount, setUnreadCount] = useState(0);
  const bellTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const previewInFlightRef = useRef(false);
  const activeRole = ROLE_OPTIONS.student;
  const ActiveRoleIcon = activeRole.icon;
  const displayName = getDisplayName(identity);
  const initial = getInitial(identity);
  const activeIdentity = getActiveIdentityOption(identity);
  const breadcrumb = formatUnitBreadcrumb(activeIdentity);

  useEffect(() => {
    let cancelled = false;
    void (async () => {
      try {
        const response = await fetch("/api/student/notifications/unread-count", {
          cache: "no-store",
          credentials: "include",
        });
        const body = await response.json().catch(() => null);
        if (!response.ok) throw new Error(body?.message ?? t("header.messagesLoadFailed"));
        if (!cancelled) setUnreadCount(typeof body?.count === "number" ? body.count : 0);
      } catch {
        // 顶栏角标是非阻塞装饰：失败时保持隐藏，不显示编造数字；具体错误在「查看全部」页呈现。
        if (!cancelled) setUnreadCount(0);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [t]);

  const loadPreview = useCallback(async () => {
    if (previewInFlightRef.current) return;
    previewInFlightRef.current = true;
    setMessagesLoading(true);
    setMessagesError("");
    try {
      const response = await fetch(`/api/student/notifications?pageSize=${PREVIEW_SIZE}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json().catch(() => null);
      if (!response.ok) throw new Error(body?.message ?? t("header.messagesLoadFailed"));
      setMessages(Array.isArray(body?.items) ? body.items.slice(0, PREVIEW_SIZE) : []);
    } catch (err) {
      setMessagesError(err instanceof Error && err.message ? err.message : t("header.messagesLoadFailed"));
    } finally {
      previewInFlightRef.current = false;
      setMessagesLoading(false);
    }
  }, [t]);

  const handleBellEnter = () => {
    if (bellTimerRef.current) clearTimeout(bellTimerRef.current);
    if (!bellOpen) {
      setBellOpen(true);
      void loadPreview();
    }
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
          <DropdownMenu
            open={bellOpen}
            onOpenChange={(open) => {
              setBellOpen(open);
              if (open) void loadPreview();
            }}
          >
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
                <span className="text-sm font-semibold">{t("header.recentMessages")}</span>
                <button
                  className="flex items-center gap-1 text-xs text-primary hover:underline"
                  onClick={() => {
                    beginNavigationFeedback("student-notifications");
                    router.push("/student/notifications");
                  }}
                >
                  {t("header.viewAll")}
                  <ArrowRight className="size-3" />
                </button>
              </div>

              {/* Message List */}
              <div className="max-h-72 overflow-y-auto">
                {messagesLoading && (
                  <div className="flex items-center justify-center gap-2 px-4 py-6 text-xs text-muted-foreground">
                    <Loader2 className="size-3.5 animate-spin" />
                    {t("header.messagesLoading")}
                  </div>
                )}
                {!messagesLoading && messagesError && (
                  <p className="px-4 py-6 text-center text-xs text-destructive">{messagesError}</p>
                )}
                {!messagesLoading && !messagesError && messages.length === 0 && (
                  <p className="px-4 py-6 text-center text-xs text-muted-foreground">
                    {t("header.messagesEmpty")}
                  </p>
                )}
                {!messagesLoading && !messagesError && messages.map((msg) => {
                  const category = resolveNotificationCategory(msg.type);
                  return (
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
                          <span className="text-[11px] text-muted-foreground/60">
                            {formatRelativeTime(msg.createdAt, tNotif)}
                          </span>
                          <Badge variant="outline" className="text-[10px] px-1 py-0">
                            {tNotif(NOTIFICATION_CATEGORY_LABEL_KEYS[category])}
                          </Badge>
                        </div>
                      </div>
                    </div>
                  );
                })}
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
                    <p className="text-xs font-medium">{tRole(activeRole.labelKey)}</p>
                    <p className="text-[11px] text-muted-foreground">{breadcrumb.unit}</p>
                  </div>
                  <Badge variant="secondary" className="text-[10px]">{t("header.current")}</Badge>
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
