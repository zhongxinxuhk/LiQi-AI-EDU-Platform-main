"use client";

import { Link, usePathname } from "@/lib/navigation";
import { useTranslations } from "@/lib/static-translations";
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
} from "lucide-react";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { ScrollArea } from "@/components/ui/scroll-area";
import { cn } from "@/lib/utils";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { getActiveIdentityOption, getDisplayName, getInitial } from "@/lib/auth/user-display";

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
  const t = useTranslations("Student");
  const displayName = getDisplayName(identity);
  const initial = getInitial(identity);
  const activeIdentity = getActiveIdentityOption(identity);
  const unitLine = activeIdentity?.collegeName || activeIdentity?.majorName || "未设置单位";

  const isActive = (href: string) => {
    const stripped = pathname.replace(/^\/(zh|en)/, "");
    return stripped === href || stripped.startsWith(href + "/");
  };

  return (
    <aside
      className={cn(
        "console-sidebar student-sidebar flex h-screen w-[208px] flex-col border-r",
        className
      )}
    >
      {/* ── Brand ── */}
      <div className="flex h-14 shrink-0 items-center gap-2 border-b border-border/70 px-3">
        <div className="console-icon-tile">
          <GraduationCap className="size-4.5" />
        </div>
        <div className="flex flex-col">
          <span className="text-sm font-semibold leading-tight text-foreground">LiQi</span>
          <span className="text-[10px] uppercase tracking-[0.18em] leading-tight text-muted-foreground">Student Console</span>
        </div>
      </div>

      {/* ── Student Info ── */}
      <div className="mx-2.5 mt-3 flex flex-col items-center gap-2.5 rounded-lg border border-border/70 bg-background/45 px-3 py-4">
        <Avatar className="size-20 shrink-0 ring-2 ring-primary/10">
          <AvatarImage src={identity?.profile?.avatarUrl ?? ""} alt={displayName} />
          <AvatarFallback className="bg-primary/10 text-xl font-semibold text-primary">
            {initial}
          </AvatarFallback>
        </Avatar>
        <div className="flex flex-col items-center gap-0.5 text-center">
          <span className="text-sm font-semibold leading-tight text-foreground">{displayName}</span>
          <span className="text-[11px] leading-tight text-muted-foreground">
            {activeIdentity?.identityNumber || "未设置学工号"}
          </span>
          <span className="text-[11px] leading-tight text-muted-foreground">
            {unitLine}
          </span>
        </div>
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
                className={cn(
                  "console-nav-link relative flex h-9 items-center gap-2.5 rounded-md pl-3 pr-3 text-[13px] font-medium transition-colors",
                  active
                    ? "text-foreground"
                    : "text-muted-foreground hover:bg-accent/50 hover:text-foreground",
                  active && "is-active"
                )}
              >
                {active && (
                  <span className="sidebar-active-bar absolute left-0 top-1.5 bottom-1.5 w-[3px] rounded-full bg-primary" />
                )}
                <Icon className="size-4 shrink-0" />
                <span>{t(item.labelKey)}</span>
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
                className={cn(
                  "console-nav-link relative flex h-9 items-center gap-2.5 rounded-md pl-3 pr-3 text-[13px] font-medium transition-colors",
                  active
                    ? "text-foreground"
                    : "text-muted-foreground hover:bg-accent/50 hover:text-foreground",
                  active && "is-active"
                )}
              >
                {active && (
                  <span className="sidebar-active-bar absolute left-0 top-1.5 bottom-1.5 w-[3px] rounded-full bg-primary" />
                )}
                <Icon className="size-4 shrink-0" />
                <span>{t(item.labelKey)}</span>
              </Link>
            );
          })}
        </nav>
      </ScrollArea>

      {/* ── Footer ── */}
      <div className="shrink-0 border-t border-border/70 px-4 py-3">
        <div className="rounded-lg border border-border/70 bg-background/45 px-3 py-2 text-[11px] text-muted-foreground">
          Learning Pro v1.0
        </div>
      </div>
    </aside>
  );
}
