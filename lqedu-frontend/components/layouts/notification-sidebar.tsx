"use client";

import { Link, usePathname } from "@/lib/navigation";
import { getTranslations } from "@/lib/static-translations";
import {
  MessageSquare,
  Settings,
  Filter,
  Volume2,
  Bot,
  GraduationCap,
  ArrowLeft,
} from "lucide-react";
import { ScrollArea } from "@/components/ui/scroll-area";
import { cn } from "@/lib/utils";

interface NotificationSidebarProps {
  className?: string;
}

const NAV_ITEMS = [
  { key: "messages", href: "/student/notifications", icon: MessageSquare, labelKey: "sidebar.messages" },
  { key: "receive", href: "/student/notifications/receive", icon: Settings, labelKey: "sidebar.receive" },
  { key: "basic", href: "/student/notifications/basic", icon: Filter, labelKey: "sidebar.basic" },
  { key: "voice", href: "/student/notifications/voice", icon: Volume2, labelKey: "sidebar.voice" },
  { key: "robot", href: "/student/notifications/robot", icon: Bot, labelKey: "sidebar.robot" },
] as const;

export function NotificationSidebar({ className }: NotificationSidebarProps) {
  const t = getTranslations("Student.notifications");
  const pathname = usePathname();

  const isActive = (href: string) => {
    const stripped = pathname.replace(/^\/(zh|en)/, "");
    if (href === "/student/notifications") {
      return stripped === "/student/notifications";
    }
    return stripped === href || stripped.startsWith(href + "/");
  };

  return (
    <aside
      className={cn(
        "student-sidebar flex h-screen w-[220px] flex-col border-r bg-card",
        className
      )}
    >
      {/* -- Brand -- */}
      <div className="flex h-12 shrink-0 items-center gap-2 border-b px-3">
        <div className="flex size-8 items-center justify-center rounded-lg bg-primary">
          <GraduationCap className="size-4.5 text-primary-foreground" />
        </div>
        <div className="flex flex-col">
          <span className="text-sm font-semibold leading-tight text-foreground">LiQi</span>
          <span className="text-[10px] leading-tight text-muted-foreground">{t("sidebar.brandSubtitle")}</span>
        </div>
      </div>

      {/* -- Navigation -- */}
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
        </nav>
      </ScrollArea>

      {/* -- Back Button -- */}
      <div className="shrink-0 border-t px-3 py-3">
        <Link
          href="/student/dashboard"
          className="flex h-9 items-center gap-2.5 rounded-md px-3 text-[13px] font-medium text-muted-foreground transition-colors hover:bg-accent/50 hover:text-foreground"
        >
          <ArrowLeft className="size-4 shrink-0" />
          <span>{t("sidebar.backToDashboard")}</span>
        </Link>
      </div>

      {/* -- Footer -- */}
      <div className="shrink-0 border-t px-4 py-2.5">
        <span className="text-[11px] text-muted-foreground/60">v1.0</span>
      </div>
    </aside>
  );
}
