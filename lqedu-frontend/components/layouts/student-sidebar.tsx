"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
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

interface StudentSidebarProps {
  className?: string;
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

export function StudentSidebar({ className }: StudentSidebarProps) {
  const pathname = usePathname();
  const t = useTranslations("Student");

  const isActive = (href: string) => {
    const stripped = pathname.replace(/^\/(zh|en)/, "");
    return stripped === href || stripped.startsWith(href + "/");
  };

  return (
    <aside
      className={cn(
        "student-sidebar flex h-screen w-[240px] flex-col border-r bg-card",
        className
      )}
    >
      {/* ── Brand ── */}
      <div className="flex h-14 shrink-0 items-center gap-2.5 border-b px-4">
        <div className="flex size-8 items-center justify-center rounded-lg bg-primary">
          <GraduationCap className="size-4.5 text-primary-foreground" />
        </div>
        <div className="flex flex-col">
          <span className="text-sm font-semibold leading-tight text-foreground">LiQi</span>
          <span className="text-[10px] leading-tight text-muted-foreground">AI 实训平台</span>
        </div>
      </div>

      {/* ── Student Info ── */}
      <div className="flex flex-col items-center gap-2.5 border-b px-4 py-4">
        <Avatar className="size-14 shrink-0 ring-2 ring-primary/10">
          <AvatarImage src="/avatar-placeholder.png" alt="Student" />
          <AvatarFallback className="bg-primary/10 text-base font-semibold text-primary">
            张
          </AvatarFallback>
        </Avatar>
        <div className="flex flex-col items-center gap-0.5 text-center">
          <span className="text-sm font-semibold leading-tight text-foreground">张明远</span>
          <span className="text-[11px] leading-tight text-muted-foreground">
            2024010001
          </span>
          <span className="text-[11px] leading-tight text-muted-foreground">
            计算机科学与技术
          </span>
        </div>
      </div>

      {/* ── Navigation ── */}
      <ScrollArea className="flex-1">
        <nav className="flex flex-col gap-0.5 px-3 py-3">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = isActive(item.href);
            return (
              <Link
                key={item.key}
                href={item.href}
                className={cn(
                  "relative flex h-9 items-center gap-2.5 rounded-md pl-3 pr-3 text-[13px] font-medium transition-colors",
                  active
                    ? "text-foreground"
                    : "text-muted-foreground hover:bg-accent/50 hover:text-foreground"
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
          <div className="my-2 mx-1 h-px bg-border" />

          {SECONDARY_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = isActive(item.href);
            return (
              <Link
                key={item.key}
                href={item.href}
                className={cn(
                  "relative flex h-9 items-center gap-2.5 rounded-md pl-3 pr-3 text-[13px] font-medium transition-colors",
                  active
                    ? "text-foreground"
                    : "text-muted-foreground hover:bg-accent/50 hover:text-foreground"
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
      <div className="shrink-0 border-t px-4 py-2.5">
        <span className="text-[11px] text-muted-foreground/60">v1.0</span>
      </div>
    </aside>
  );
}
