"use client";

import { useTranslations } from "next-intl";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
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
  Shield,
  ChevronRight,
} from "lucide-react";

export function AdminHeader() {
  const t = useTranslations("Admin");

  return (
    <header className="student-header flex h-14 shrink-0 items-center justify-between border-b bg-card/80 px-5 backdrop-blur-sm">
      {/* Breadcrumb */}
      <div className="flex items-center gap-1.5 text-sm">
        <span className="text-muted-foreground">北京大学</span>
        <ChevronRight className="size-3.5 text-muted-foreground/60" />
        <span className="font-medium text-foreground">管理后台</span>
      </div>

      {/* Right side actions */}
      <div className="flex items-center gap-1">
        <LocaleSwitcher />
        <ThemeToggle />

        <DropdownMenu>
          <DropdownMenuTrigger className="flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm transition-colors hover:bg-accent focus:outline-none">
            <Avatar className="size-7">
              <AvatarImage src="/avatar-placeholder.png" alt="Admin" />
              <AvatarFallback className="bg-primary/10 text-xs font-medium text-primary">
                管
              </AvatarFallback>
            </Avatar>
            <span className="hidden text-sm font-medium sm:inline">
              管理员
            </span>
            <ChevronDown className="size-3.5 text-muted-foreground" />
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="w-56">
            {/* User info */}
            <DropdownMenuLabel className="font-normal">
              <div className="flex flex-col gap-1">
                <p className="text-sm font-medium text-foreground">管理员</p>
                <p className="text-xs text-muted-foreground">
                  admin@pku.edu.cn
                </p>
              </div>
            </DropdownMenuLabel>
            <DropdownMenuSeparator />
            {/* Role indicator */}
            <DropdownMenuItem className="gap-2">
              <Shield className="size-4 text-primary" />
              <div className="flex flex-col">
                <span>{t("header.accountManage")}</span>
                <span className="text-xs text-muted-foreground">超级管理员</span>
              </div>
            </DropdownMenuItem>
            <DropdownMenuItem className="gap-2">
              <Settings className="size-4" />
              {t("header.settings")}
            </DropdownMenuItem>
            <DropdownMenuItem className="gap-2">
              <RefreshCw className="size-4" />
              切换角色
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
