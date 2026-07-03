"use client";

import { useState } from "react";
import { useRouter } from "@/lib/navigation";
import { useTranslations } from "@/lib/static-translations";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { ThemeToggle } from "@/components/theme-toggle";
import { logoutAndRedirect } from "@/lib/auth/logout-client";
import { LogoutOverlay } from "@/components/auth/logout-overlay";
import { RoleSwitcherSheet } from "@/components/layouts/role-switcher-sheet";
import {
  ChevronRight,
  Settings,
  RefreshCw,
  LogOut,
  ChevronDown,
} from "lucide-react";

export function TeacherHeader() {
  const t = useTranslations("Teacher");
  const router = useRouter();
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [loggingOut, setLoggingOut] = useState(false);

  return (
    <>
      <header className="student-header flex h-14 shrink-0 items-center justify-between border-b bg-card/80 px-5 backdrop-blur-sm">
        {/* Breadcrumb */}
        <div className="flex items-center gap-1.5 text-sm">
          <span className="text-muted-foreground">北京大学</span>
          <ChevronRight className="size-3.5 text-muted-foreground/60" />
          <span className="font-medium text-foreground">计算机科学与技术学院</span>
        </div>

        <div className="flex items-center gap-1">
          <ThemeToggle />

          <DropdownMenu>
            <DropdownMenuTrigger className="flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm transition-colors hover:bg-accent focus:outline-none">
              <Avatar className="size-7">
                <AvatarImage src="/avatar-placeholder.png" alt="Teacher" />
                <AvatarFallback className="bg-emerald-100 text-xs font-medium text-emerald-700 dark:bg-emerald-900 dark:text-emerald-300">
                  李
                </AvatarFallback>
              </Avatar>
              <span className="hidden text-sm font-medium sm:inline">
                李教授
              </span>
              <ChevronDown className="size-3.5 text-muted-foreground" />
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="w-56">
              {/* User info header */}
              <div className="px-3 py-2.5">
                <p className="text-sm font-medium text-foreground">李教授</p>
                <p className="text-xs text-muted-foreground">teacher@pku.edu.cn</p>
              </div>
              <DropdownMenuSeparator />
              {/* Role indicator */}
              <div className="px-3 py-1.5">
                <span className="inline-flex items-center rounded-full bg-primary/10 px-2 py-0.5 text-[11px] font-medium text-primary">
                  教师
                </span>
              </div>
              <DropdownMenuSeparator />
              <DropdownMenuItem
                className="gap-2"
                onClick={() => router.push("/teacher/settings")}
              >
                <Settings className="size-4" />
                {t("header.settings")}
              </DropdownMenuItem>
              <DropdownMenuItem
                className="gap-2"
                onClick={() => setSwitcherOpen(true)}
              >
                <RefreshCw className="size-4" />
                {t("header.switchRole")}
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
        currentRole="teacher"
      />
      <LogoutOverlay show={loggingOut} />
    </>
  );
}
