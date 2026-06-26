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
} from "lucide-react";
import { Separator } from "@/components/ui/separator";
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
        "flex h-screen shrink-0 flex-col border-r bg-card transition-all duration-300",
        collapsed ? "w-[64px]" : "w-[220px]",
        className
      )}
    >
      {/* Logo */}
      <div className="flex h-14 items-center justify-between px-4">
        <div className="flex items-center gap-2 overflow-hidden">
          <div className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-emerald-600 text-xs font-bold text-white">
            LQ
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

      <Separator />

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
                "flex h-9 items-center gap-3 rounded-lg px-3 text-sm font-medium transition-colors",
                "hover:bg-accent hover:text-accent-foreground",
                active
                  ? "bg-emerald-600 text-white hover:bg-emerald-700 hover:text-white"
                  : "text-muted-foreground",
                collapsed && "justify-center px-0"
              )}
            >
              <Icon className="size-4 shrink-0" />
              {!collapsed && <span>{t(item.labelKey)}</span>}
            </Link>
          );
        })}
      </nav>

      <Separator />

      {/* Footer */}
      <div className="px-4 py-3 text-center text-[11px] text-muted-foreground">
        {collapsed ? "v1.0" : "LiQi AI 实训平台 v1.0"}
      </div>
    </aside>
  );
}
