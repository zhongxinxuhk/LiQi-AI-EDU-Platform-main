"use client";

import { useTranslations } from "next-intl";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { ThemeToggle } from "@/components/theme-toggle";
import { LocaleSwitcher } from "@/components/locale-switcher";
import {
  User,
  Settings,
  RefreshCw,
  LogOut,
  ChevronDown,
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
      <div className="flex items-center gap-1">
        <LocaleSwitcher />
        <ThemeToggle />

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
              <User className="size-4" />
              {t("header.accountManage")}
            </DropdownMenuItem>
            <DropdownMenuItem className="gap-2">
              <RefreshCw className="size-4" />
              {t("header.switchRole")}
            </DropdownMenuItem>
            <DropdownMenuItem className="gap-2">
              <Settings className="size-4" />
              {t("header.settings")}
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
