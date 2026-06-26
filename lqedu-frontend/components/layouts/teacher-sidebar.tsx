"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
import { useState } from "react";
import {
  Home,
  BookOpen,
  FlaskConical,
  BarChart3,
  Monitor,
  Brain,
  ChevronLeft,
  ChevronRight,
  GraduationCap,
} from "lucide-react";
import { cn } from "@/lib/utils";

interface TeacherSidebarProps {
  className?: string;
}

const NAV_ITEMS = [
  { key: "home", href: "/teacher/dashboard", icon: Home, labelKey: "nav.home" },
  { key: "courses", href: "/teacher/courses", icon: BookOpen, labelKey: "nav.courses" },
  { key: "experiments", href: "/teacher/experiments", icon: FlaskConical, labelKey: "nav.experiments" },
  { key: "grading", href: "/teacher/grading", icon: BarChart3, labelKey: "nav.grading" },
  { key: "monitor", href: "/teacher/monitor", icon: Monitor, labelKey: "nav.monitor" },
  { key: "aiTools", href: "/teacher/ai-tools", icon: Brain, labelKey: "nav.aiTools" },
] as const;

export function TeacherSidebar({ className }: TeacherSidebarProps) {
  const pathname = usePathname();
  const t = useTranslations("Teacher");
  const [collapsed, setCollapsed] = useState(false);

  const isActive = (href: string) => {
    const stripped = pathname.replace(/^\/(zh|en)/, "");
    return stripped === href || stripped.startsWith(href + "/");
  };

  return (
    <aside
      className={cn(
        "student-sidebar flex h-screen shrink-0 flex-col border-r bg-card transition-all duration-300",
        collapsed ? "w-[64px]" : "w-[240px]",
        className
      )}
    >
      {/* Logo */}
      <div className="flex h-14 items-center justify-between px-4">
        <div className="flex items-center gap-2 overflow-hidden">
          <div className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground">
            <GraduationCap className="size-5" />
          </div>
          {!collapsed && (
            <span className="text-sm font-semibold whitespace-nowrap">LiQi AI 教师端</span>
          )}
        </div>
        <button
          onClick={() => setCollapsed(!collapsed)}
          className="flex size-7 shrink-0 items-center justify-center rounded-md text-muted-foreground transition-colors hover:bg-accent hover:text-foreground"
        >
          {collapsed ? <ChevronRight className="size-4" /> : <ChevronLeft className="size-4" />}
        </button>
      </div>

      <div className="mx-4 h-px bg-border" />

      {/* Navigation */}
      <nav className="flex flex-1 flex-col gap-1 p-2">
        {NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          const active = isActive(item.href);
          return (
            <Link
              key={item.key}
              href={item.href}
              title={collapsed ? t(item.labelKey) : undefined}
              className={cn(
                "relative flex h-9 items-center gap-3 rounded-lg px-3 text-sm font-medium transition-colors",
                active
                  ? "text-foreground"
                  : "text-muted-foreground hover:bg-accent/50 hover:text-foreground",
                collapsed && "justify-center px-0"
              )}
            >
              {active && (
                <span className="sidebar-active-bar absolute left-0 top-1.5 bottom-1.5 w-[3px] rounded-full bg-primary" />
              )}
              <Icon className="size-4 shrink-0" />
              {!collapsed && <span>{t(item.labelKey)}</span>}
            </Link>
          );
        })}
      </nav>

      <div className="mx-4 h-px bg-border" />

      {/* Footer */}
      <div className="px-4 py-3 text-center text-[11px] text-muted-foreground">
        v1.0
      </div>
    </aside>
  );
}
