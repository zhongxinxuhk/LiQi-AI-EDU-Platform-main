"use client";

import { Link, usePathname } from "@/lib/navigation";
import { getTranslations } from "@/lib/static-translations";
import { useState } from "react";
import {
  LayoutDashboard,
  Users,
  BookOpen,
  FlaskConical,
  Settings,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Shield,
  Activity,
  Server,
  GraduationCap,
  Cpu,
} from "lucide-react";
import { ScrollArea } from "@/components/ui/scroll-area";
import { cn } from "@/lib/utils";

interface AdminSidebarProps {
  className?: string;
}

const NAV_ITEMS = [
  {
    key: "dashboard",
    icon: LayoutDashboard,
    labelKey: "nav.dashboard",
    href: "/admin/dashboard",
  },
  {
    key: "users",
    icon: Users,
    labelKey: "nav.users",
    children: [
      { key: "userList", labelKey: "nav.userList", href: "/admin/users" },
      { key: "classes", labelKey: "nav.classes", href: "/admin/classes" },
      { key: "roles", labelKey: "nav.roles", href: "/admin/users/roles" },
      { key: "applications", labelKey: "nav.applications", href: "/admin/applications" },
    ],
  },
  {
    key: "courses",
    icon: BookOpen,
    labelKey: "nav.courses",
    children: [
      { key: "courseList", labelKey: "nav.courseList", href: "/admin/courses" },
      { key: "templates", labelKey: "nav.templates", href: "/admin/courses/templates" },
    ],
  },
  {
    key: "experiments",
    icon: FlaskConical,
    labelKey: "nav.experiments",
    children: [
      { key: "expList", labelKey: "nav.expList", href: "/admin/experiments" },
      { key: "expTemplates", labelKey: "nav.expTemplates", href: "/admin/experiments/templates" },
    ],
  },
  {
    key: "resources",
    icon: Server,
    labelKey: "nav.resources",
    children: [
      { key: "compute", labelKey: "nav.compute", href: "/admin/resources/compute" },
      { key: "storage", labelKey: "nav.storage", href: "/admin/resources/storage" },
      { key: "images", labelKey: "nav.images", href: "/admin/resources/images" },
    ],
  },
  {
    key: "monitoring",
    icon: Activity,
    labelKey: "nav.monitoring",
    children: [
      { key: "realtime", labelKey: "nav.realtime", href: "/admin/monitoring" },
      { key: "alerts", labelKey: "nav.alerts", href: "/admin/monitoring/alerts" },
    ],
  },
  {
    key: "security",
    icon: Shield,
    labelKey: "nav.security",
    children: [
      { key: "audit", labelKey: "nav.audit", href: "/admin/security/audit" },
      { key: "compliance", labelKey: "nav.compliance", href: "/admin/security/compliance" },
    ],
  },
  {
    key: "aiModels",
    icon: Cpu,
    labelKey: "nav.aiModels",
    href: "/admin/ai-models",
  },
  {
    key: "settings",
    icon: Settings,
    labelKey: "nav.settings",
    href: "/admin/settings",
  },
] as const;

export function AdminSidebar({ className }: AdminSidebarProps) {
  const pathname = usePathname();
  const t = getTranslations("Admin");
  const [collapsed, setCollapsed] = useState(false);
  const [openGroups, setOpenGroups] = useState<string[]>([]);

  const isActive = (href: string) => {
    const stripped = pathname.replace(/^\/(zh|en)/, "");
    return stripped === href || stripped.startsWith(href + "/");
  };

  const isGroupActive = (children: readonly { href: string }[]) =>
    children.some((child) => isActive(child.href));

  const toggleGroup = (key: string) => {
    setOpenGroups((prev) =>
      prev.includes(key) ? prev.filter((k) => k !== key) : [...prev, key]
    );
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
            <GraduationCap className="size-4" />
          </div>
          {!collapsed && (
            <div className="min-w-0">
              <span className="block truncate text-sm font-semibold">{t("nav.brand")}</span>
              <span className="block text-[10px] uppercase tracking-[0.18em] text-muted-foreground">Admin Console</span>
            </div>
          )}
        </div>
      </div>

      <div className="mx-4 h-px bg-border/70" />

      {/* Navigation */}
      <ScrollArea className="flex-1">
        <nav className="flex flex-col gap-1 p-2">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const hasChildren = "children" in item && item.children;

            if (!hasChildren && "href" in item) {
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
            }

            if (hasChildren) {
              const groupActive = isGroupActive(item.children);
              const isGroupOpen = openGroups.includes(item.key) || groupActive;
              return (
                <div key={item.key}>
                  <button
                    type="button"
                    onClick={() => toggleGroup(item.key)}
                    title={collapsed ? t(item.labelKey) : undefined}
                    aria-expanded={isGroupOpen}
                    className={cn(
                      "console-nav-link relative flex h-9 w-full items-center gap-2.5 rounded-md px-3 text-sm font-medium transition-colors",
                      groupActive
                        ? "text-foreground"
                        : "text-muted-foreground hover:bg-accent/50 hover:text-foreground",
                      groupActive && "is-active",
                      collapsed && "justify-center px-0"
                    )}
                  >
                    {groupActive && (
                      <span className="sidebar-active-bar absolute left-0 top-1.5 bottom-1.5 w-[3px] rounded-full" />
                    )}
                    <Icon className="console-nav-icon size-4 shrink-0" />
                    {!collapsed && (
                      <>
                        <span className="console-nav-label flex-1 text-left">
                          {t(item.labelKey)}
                        </span>
                        <ChevronDown
                          className={cn(
                            "size-3.5 transition-transform",
                            isGroupOpen && "rotate-180"
                          )}
                        />
                      </>
                    )}
                  </button>
                  {isGroupOpen && !collapsed && (
                    <div className="console-subnav ml-5 mt-1 flex flex-col gap-0.5 border-l border-border/70 pl-2">
                      {item.children.map((child) => {
                        const active = isActive(child.href);
                        return (
                          <Link
                            key={child.key}
                            href={child.href}
                            className={cn(
                              "console-nav-link relative flex h-7 items-center rounded-md px-2.5 text-[12px] font-medium transition-colors",
                              active
                                ? "text-foreground"
                                : "text-muted-foreground hover:bg-accent/50 hover:text-foreground",
                              active && "is-active"
                            )}
                          >
                            {active && (
                              <span className="sidebar-active-bar absolute left-0 top-1 bottom-1 w-[3px] rounded-full" />
                            )}
                            <span className="console-nav-label">{t(child.labelKey)}</span>
                          </Link>
                        );
                      })}
                    </div>
                  )}
                </div>
              );
            }

            return null;
          })}
        </nav>
      </ScrollArea>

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
