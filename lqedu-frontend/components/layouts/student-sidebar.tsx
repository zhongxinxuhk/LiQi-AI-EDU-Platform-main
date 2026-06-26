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
  Bell,
  FileText,
  Calendar,
  LayoutGrid,
} from "lucide-react";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Badge } from "@/components/ui/badge";
import { ScrollArea } from "@/components/ui/scroll-area";
import { Separator } from "@/components/ui/separator";
import { cn } from "@/lib/utils";

interface StudentSidebarProps {
  className?: string;
}

const NAV_ITEMS = [
  {
    key: "home",
    href: "/student/dashboard",
    icon: Home,
    labelKey: "nav.home",
  },
  {
    key: "courses",
    href: "/student/courses",
    icon: BookOpen,
    labelKey: "nav.courses",
  },
  {
    key: "lab",
    href: "/student/lab",
    icon: FlaskConical,
    labelKey: "nav.lab",
  },
  {
    key: "ai",
    href: "/student/ai",
    icon: Brain,
    labelKey: "nav.ai",
  },
  {
    key: "exam",
    href: "/student/exam",
    icon: ClipboardCheck,
    labelKey: "nav.exam",
  },
  {
    key: "competition",
    href: "/student/competition",
    icon: Trophy,
    labelKey: "nav.competition",
  },
] as const;

const SECONDARY_ITEMS = [
  {
    key: "profile",
    href: "/student/profile",
    icon: User,
    labelKey: "nav.profile",
  },
  {
    key: "notifications",
    href: "/student/notifications",
    icon: Bell,
    labelKey: "nav.notifications",
    badge: 3,
  },
  {
    key: "applications",
    href: "/student/applications",
    icon: FileText,
    labelKey: "nav.applications",
  },
  {
    key: "schedule",
    href: "/student/schedule",
    icon: Calendar,
    labelKey: "nav.schedule",
  },
  {
    key: "apps",
    href: "/student/apps",
    icon: LayoutGrid,
    labelKey: "nav.apps",
  },
] as const;

export function StudentSidebar({ className }: StudentSidebarProps) {
  const pathname = usePathname();
  const t = useTranslations("Student");

  const isActive = (href: string) => {
    // Strip locale prefix for comparison
    const stripped = pathname.replace(/^\/(zh|en)/, "");
    return stripped === href || stripped.startsWith(href + "/");
  };

  return (
    <aside
      className={cn(
        "flex h-screen w-[220px] flex-col border-r bg-card",
        className
      )}
    >
      {/* Student Info Card */}
      <div className="flex flex-col items-center gap-3 px-4 pt-6 pb-4">
        <Avatar className="size-16 ring-2 ring-primary/10">
          <AvatarImage src="/avatar-placeholder.png" alt="Student" />
          <AvatarFallback className="bg-primary/10 text-lg font-semibold text-primary">
            张
          </AvatarFallback>
        </Avatar>
        <div className="flex flex-col items-center gap-0.5 text-center">
          <span className="text-sm font-semibold text-foreground">
            张明远
          </span>
          <span className="text-xs text-muted-foreground">
            2024010001 · 计算机科学与技术
          </span>
          <span className="text-xs text-muted-foreground">
            人工智能学院 · 2024级
          </span>
        </div>
      </div>

      <Separator />

      {/* Primary Navigation */}
      <ScrollArea className="flex-1 px-2">
        <nav className="flex flex-col gap-0.5 py-2">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = isActive(item.href);
            return (
              <Link
                key={item.key}
                href={item.href}
                className={cn(
                  "flex h-9 items-center gap-3 rounded-lg px-3 text-sm font-medium transition-colors",
                  "hover:bg-accent hover:text-accent-foreground",
                  active
                    ? "bg-primary text-primary-foreground hover:bg-primary/90 hover:text-primary-foreground"
                    : "text-muted-foreground"
                )}
              >
                <Icon className="size-4 shrink-0" />
                <span>{t(item.labelKey)}</span>
              </Link>
            );
          })}

          <Separator className="my-2" />

          {SECONDARY_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = isActive(item.href);
            return (
              <Link
                key={item.key}
                href={item.href}
                className={cn(
                  "flex h-9 items-center gap-3 rounded-lg px-3 text-sm font-medium transition-colors",
                  "hover:bg-accent hover:text-accent-foreground",
                  active
                    ? "bg-primary text-primary-foreground hover:bg-primary/90 hover:text-primary-foreground"
                    : "text-muted-foreground"
                )}
              >
                <Icon className="size-4 shrink-0" />
                <span className="flex-1">{t(item.labelKey)}</span>
                {"badge" in item && item.badge ? (
                  <Badge
                    variant="destructive"
                    className="ml-auto flex size-5 items-center justify-center rounded-full p-0 text-[10px]"
                  >
                    {item.badge}
                  </Badge>
                ) : null}
              </Link>
            );
          })}
        </nav>
      </ScrollArea>

      {/* Footer */}
      <Separator />
      <div className="px-4 py-3 text-center text-[11px] text-muted-foreground">
        LiQi AI 实训平台 v1.0
      </div>
    </aside>
  );
}
