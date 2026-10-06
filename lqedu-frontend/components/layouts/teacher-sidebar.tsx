"use client";

import { Link, usePathname } from "@/lib/navigation";
import { getTranslations } from "@/lib/static-translations";
import { useState } from "react";
import {
  Home,
  Users,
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
  { key: "classes", href: "/teacher/classes", icon: Users, labelKey: "nav.classes" },
  { key: "courses", href: "/teacher/courses", icon: BookOpen, labelKey: "nav.courses" },
  { key: "experiments", href: "/teacher/experiments", icon: FlaskConical, labelKey: "nav.experiments" },
  { key: "grading", href: "/teacher/grading", icon: BarChart3, labelKey: "nav.grading" },
  { key: "monitor", href: "/teacher/monitor", icon: Monitor, labelKey: "nav.monitor" },
  { key: "aiTools", href: "/teacher/ai-tools", icon: Brain, labelKey: "nav.aiTools" },
] as const;

export function TeacherSidebar({ className }: TeacherSidebarProps) {
  const pathname = usePathname();
  const t = getTranslations("Teacher");
  const [collapsed, setCollapsed] = useState(false);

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
      {/* Logo */}
      <div className={cn("flex h-14 items-center px-3", collapsed ? "justify-center" : "justify-start")}>
        <div className="flex items-center gap-2 overflow-hidden">
          <div className="console-icon-tile shrink-0">
            <GraduationCap className="size-5" />
          </div>
          {!collapsed && (
            <div className="min-w-0">
              <span className="block truncate text-sm font-semibold">{t("nav.brand")}</span>
              <span className="block text-[10px] uppercase tracking-[0.18em] text-muted-foreground">Teacher Console</span>
            </div>
          )}
        </div>
      </div>

      <div className="mx-4 h-px bg-border/70" />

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
                "console-nav-link relative flex h-9 items-center gap-2.5 rounded-md px-3 text-sm font-medium transition-colors",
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
