"use client";

import { Link, usePathname } from "@/lib/navigation";
import { getTranslations } from "@/lib/static-translations";
import { useState } from "react";
import {
  Home,
  BookOpen,
  FlaskConical,
  Brain,
  ClipboardCheck,
  Trophy,
  User,
  FileText,
  Calendar,
  LayoutGrid,
  GraduationCap,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { ScrollArea } from "@/components/ui/scroll-area";
import { cn } from "@/lib/utils";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { getActiveIdentityOption, getDisplayName, getInitial, IDENTITY_UNAVAILABLE } from "@/lib/auth/user-display";

interface StudentSidebarProps {
  className?: string;
  identity: AuthenticatedIdentity | null;
}

const NAV_ITEMS = [
  { key: "home", href: "/student/dashboard", icon: Home, labelKey: "nav.home" },
  { key: "courses", href: "/student/courses", icon: BookOpen, labelKey: "nav.courses" },
  { key: "lab", href: "/student/lab", icon: FlaskConical, labelKey: "nav.lab" },
  { key: "ai", href: "/student/ai", icon: Brain, labelKey: "nav.ai" },
  { key: "exam", href: "/student/exam", icon: ClipboardCheck, labelKey: "nav.exam" },
  { key: "competition", href: "/student/competition", icon: Trophy, labelKey: "nav.competition" },
] as const;

const SECONDARY_ITEMS = [
  { key: "profile", href: "/student/profile", icon: User, labelKey: "nav.profile" },
  { key: "applications", href: "/student/applications", icon: FileText, labelKey: "nav.applications" },
  { key: "schedule", href: "/student/schedule", icon: Calendar, labelKey: "nav.schedule" },
  { key: "apps", href: "/student/apps", icon: LayoutGrid, labelKey: "nav.apps" },
] as const;

export function StudentSidebar({ className, identity }: StudentSidebarProps) {
  const pathname = usePathname();
  const t = getTranslations("Student");
  const [collapsed, setCollapsed] = useState(false);
  const displayName = getDisplayName(identity);
  const initial = getInitial(identity);
  const activeIdentity = getActiveIdentityOption(identity);
  // 「未设置…」= 已登录但资料里该字段为空；「身份信息不可用」= 压根没取到身份。
  // 两者不能混用（见 lib/auth/user-display.ts 的 IDENTITY_UNAVAILABLE 说明）。
  const identityNumberLine = activeIdentity
    ? activeIdentity.identityNumber || t("nav.noIdentityNumber")
    : IDENTITY_UNAVAILABLE;
  const unitLine = activeIdentity
    ? activeIdentity.collegeName || activeIdentity.majorName || t("nav.noUnit")
    : IDENTITY_UNAVAILABLE;

  const isActive = (href: string) => {
    const stripped = pathname.replace(/^\/(zh|en)/, "");
    return stripped === href || stripped.startsWith(href + "/");
  };

  return (
    <aside
      className={cn(
        "console-sidebar student-sidebar flex h-screen shrink-0 flex-col border-r transition-all duration-300 ease-out",
        collapsed ? "w-[64px]" : "w-[208px]",
        className
      )}
    >
      {/* ── Brand ── */}
      <div
        className={cn(
          "flex h-14 shrink-0 items-center border-b border-border/70 px-3",
          collapsed ? "justify-center" : "justify-start"
        )}
      >
        <div className="flex min-w-0 items-center gap-2 overflow-hidden">
          <div className="console-icon-tile shrink-0">
            <GraduationCap className="size-4.5" />
          </div>
          {!collapsed && (
            <div className="flex min-w-0 flex-col">
              <span className="truncate text-sm font-semibold leading-tight text-foreground">LiQi</span>
              <span className="truncate text-[10px] uppercase tracking-[0.18em] leading-tight text-muted-foreground">Student Console</span>
            </div>
          )}
        </div>
      </div>

      {/* ── Student Info ── */}
      <div
        className={cn(
          "console-profile-card mx-2.5 mt-3 flex flex-col items-center gap-2.5 rounded-lg border border-border/70 bg-background/45 px-3 py-4",
          collapsed && "mx-2 px-1.5 py-2.5"
        )}
      >
        <Avatar className={cn("shrink-0 ring-2 ring-primary/10 transition-all duration-300", collapsed ? "size-9" : "size-20")}>
          <AvatarImage src={identity?.profile?.avatarUrl ?? ""} alt={displayName} />
          <AvatarFallback className={cn("bg-primary/10 font-semibold text-primary", collapsed ? "text-xs" : "text-xl")}>
            {initial}
          </AvatarFallback>
        </Avatar>
        {!collapsed && (
          <div className="flex flex-col items-center gap-0.5 text-center">
            <span className="text-sm font-semibold leading-tight text-foreground">{displayName}</span>
            <span className="text-[11px] leading-tight text-muted-foreground">
              {identityNumberLine}
            </span>
            <span className="text-[11px] leading-tight text-muted-foreground">
              {unitLine}
            </span>
          </div>
        )}
      </div>

      {/* ── Navigation ── */}
      <ScrollArea className="flex-1">
        <nav className="flex flex-col gap-0.5 px-2.5 py-3">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = isActive(item.href);
            return (
              <Link
                key={item.key}
                href={item.href}
                title={collapsed ? t(item.labelKey) : undefined}
                className={cn(
                  "console-nav-link relative flex h-9 items-center gap-2.5 rounded-md pl-3 pr-3 text-[13px] font-medium transition-colors",
                  active
                    ? "text-foreground"
                    : "text-muted-foreground hover:bg-accent/50 hover:text-foreground",
                  active && "is-active",
                  collapsed && "justify-center px-0"
                )}
              >
                {active && (
                  <span className="sidebar-active-bar absolute left-0 top-1.5 bottom-1.5 w-[3px] rounded-full" />
                )}
                <Icon className="console-nav-icon size-4 shrink-0" />
                {!collapsed && <span className="console-nav-label">{t(item.labelKey)}</span>}
              </Link>
            );
          })}

          {/* ── Divider ── */}
          <div className="my-2 mx-1 h-px bg-border/70" />

          {SECONDARY_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = isActive(item.href);
            return (
              <Link
                key={item.key}
                href={item.href}
                title={collapsed ? t(item.labelKey) : undefined}
                className={cn(
                  "console-nav-link relative flex h-9 items-center gap-2.5 rounded-md pl-3 pr-3 text-[13px] font-medium transition-colors",
                  active
                    ? "text-foreground"
                    : "text-muted-foreground hover:bg-accent/50 hover:text-foreground",
                  active && "is-active",
                  collapsed && "justify-center px-0"
                )}
              >
                {active && (
                  <span className="sidebar-active-bar absolute left-0 top-1.5 bottom-1.5 w-[3px] rounded-full" />
                )}
                <Icon className="console-nav-icon size-4 shrink-0" />
                {!collapsed && <span className="console-nav-label">{t(item.labelKey)}</span>}
              </Link>
            );
          })}
        </nav>
      </ScrollArea>

      {/* ── Footer ── */}
      <div className={cn("shrink-0 border-t border-border/70 px-3 py-3", collapsed && "px-2")}>
        <button
          onClick={() => setCollapsed(!collapsed)}
          className={cn(
            "console-bottom-collapse console-collapse-button flex h-9 w-full items-center justify-center gap-2 rounded-lg border border-border/70 bg-background/45 px-3 text-[12px] font-medium text-muted-foreground transition-colors hover:bg-accent hover:text-foreground",
            collapsed && "px-0"
          )}
          aria-label={collapsed ? t("nav.expandSidebar") : t("nav.collapseSidebar")}
        >
          {collapsed ? <ChevronRight className="size-4" /> : <ChevronLeft className="size-4" />}
          {!collapsed && <span>{t("nav.collapseSidebar")}</span>}
        </button>
      </div>
    </aside>
  );
}
