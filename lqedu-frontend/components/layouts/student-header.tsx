"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
  DropdownMenuLabel,
} from "@/components/ui/dropdown-menu";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { ThemeToggle } from "@/components/theme-toggle";
import { LocaleSwitcher } from "@/components/locale-switcher";
import {
  User,
  Settings,
  RefreshCw,
  LogOut,
  ChevronDown,
  Building2,
  GraduationCap,
} from "lucide-react";

export function StudentHeader() {
  const t = useTranslations("Student");

  return (
    <header className="flex h-14 shrink-0 items-center justify-between border-b bg-card px-4">
      {/* Left: Platform Name */}
      <div className="flex items-center gap-2">
        <span className="text-base font-semibold text-foreground">
          LiQi AI 实训平台
        </span>
      </div>

      {/* Right: Controls */}
      <div className="flex items-center gap-1.5">
        <LocaleSwitcher />
        <ThemeToggle />

        {/* Settings Button */}
        <Link href="/student/settings">
          <Button variant="ghost" size="sm" className="gap-1.5">
            <Settings className="size-4" />
            <span className="hidden sm:inline">{t("header.settings")}</span>
          </Button>
        </Link>

        {/* Switch Role */}
        <DropdownMenu>
          <DropdownMenuTrigger className="flex items-center gap-1.5 rounded-lg px-2 py-1.5 text-sm transition-colors hover:bg-accent focus:outline-none">
            <RefreshCw className="size-4" />
            <span className="hidden sm:inline">{t("header.switchRole")}</span>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="w-56">
            <DropdownMenuLabel className="text-xs text-muted-foreground">
              {t("header.switchRole")}
            </DropdownMenuLabel>
            <DropdownMenuSeparator />
            <DropdownMenuItem className="gap-2">
              <GraduationCap className="size-4 text-blue-500" />
              <div className="flex flex-col">
                <span className="text-sm font-medium">学生</span>
                <span className="text-xs text-muted-foreground">人工智能学院 · 2024级</span>
              </div>
            </DropdownMenuItem>
            <DropdownMenuItem className="gap-2">
              <Building2 className="size-4 text-green-500" />
              <div className="flex flex-col">
                <span className="text-sm font-medium">教师（演示）</span>
                <span className="text-xs text-muted-foreground">计算机科学与技术学院</span>
              </div>
            </DropdownMenuItem>
            <DropdownMenuItem className="gap-2">
              <Building2 className="size-4 text-purple-500" />
              <div className="flex flex-col">
                <span className="text-sm font-medium">管理员（演示）</span>
                <span className="text-xs text-muted-foreground">系统管理</span>
              </div>
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>

        {/* User Dropdown */}
        <DropdownMenu>
          <DropdownMenuTrigger className="flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm transition-colors hover:bg-accent focus:outline-none">
            <Avatar className="size-7">
              <AvatarImage src="/avatar-placeholder.png" alt="Student" />
              <AvatarFallback className="bg-primary/10 text-xs font-medium text-primary">
                张
              </AvatarFallback>
            </Avatar>
            <span className="hidden text-sm font-medium sm:inline">
              张明远
            </span>
            <ChevronDown className="size-3.5 text-muted-foreground" />
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="w-48">
            <DropdownMenuItem className="gap-2">
              <Settings className="size-4" />
              {t("header.settings")}
            </DropdownMenuItem>
            <DropdownMenuItem className="gap-2">
              <RefreshCw className="size-4" />
              {t("header.switchRole")}
            </DropdownMenuItem>
            <DropdownMenuSeparator />
            <DropdownMenuItem className="gap-2 text-destructive focus:text-destructive">
              <LogOut className="size-4" />
              {t("header.logout")}
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>
    </header>
  );
}
