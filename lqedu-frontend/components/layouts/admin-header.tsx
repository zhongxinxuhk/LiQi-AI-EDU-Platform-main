"use client";

import { useState } from "react";
import { useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import { getTranslations } from "@/lib/static-translations";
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
import { ROLE_OPTIONS, RoleSwitcherSheet } from "@/components/layouts/role-switcher-sheet";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import {
  formatIdentityLine,
  formatUnitBreadcrumb,
  getActiveIdentityOption,
  getDisplayName,
  getInitial,
} from "@/lib/auth/user-display";
import {
  Settings,
  RefreshCw,
  LogOut,
  ChevronDown,
  ChevronRight,
} from "lucide-react";

export function AdminHeader({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = getTranslations("Admin");
  const tRole = getTranslations("Common.roleSwitcher");
  const router = useRouter();
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [loggingOut, setLoggingOut] = useState(false);
  const displayName = getDisplayName(identity);
  const initial = getInitial(identity);
  const activeIdentity = getActiveIdentityOption(identity);
  const breadcrumb = formatUnitBreadcrumb(activeIdentity);
  const activeRole = ROLE_OPTIONS.admin;
  const ActiveRoleIcon = activeRole.icon;

  return (
    <>
      <header className="console-header student-header flex h-14 shrink-0 items-center justify-between border-b px-5 backdrop-blur-xl">
        {/* Breadcrumb */}
        <div className="flex items-center gap-1.5 text-sm">
          <span className="rounded-full border border-border/70 bg-background/50 px-2.5 py-1 text-xs text-muted-foreground">{breadcrumb.school}</span>
          <ChevronRight className="size-3.5 text-muted-foreground/60" />
          <span className="rounded-full border border-primary/20 bg-primary/10 px-2.5 py-1 text-xs font-medium text-primary">{breadcrumb.unit}</span>
        </div>

        {/* Right side actions */}
        <div className="flex items-center gap-1">
          <ThemeToggle />

          <DropdownMenu>
            <DropdownMenuTrigger className="flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm transition-colors hover:bg-accent focus:outline-none">
              <Avatar className="size-7">
                <AvatarImage src={identity?.profile?.avatarUrl ?? ""} alt={displayName} />
                <AvatarFallback className="bg-primary/10 text-xs font-medium text-primary">
                  {initial}
                </AvatarFallback>
              </Avatar>
              <span className="hidden text-sm font-medium sm:inline">
                {displayName}
              </span>
              <ChevronDown className="size-3.5 text-muted-foreground" />
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="w-56">
              {/* User info */}
              <div className="px-3 py-2.5">
                <div className="flex flex-col gap-1">
                  <p className="text-sm font-medium text-foreground">{displayName}</p>
                  <p className="text-xs text-muted-foreground">
                    {identity?.profile?.email || formatIdentityLine(activeIdentity)}
                  </p>
                </div>
              </div>
              <DropdownMenuSeparator />
              {/* Role indicator */}
              <div className="px-3 py-1.5">
                <div className="flex items-center gap-2">
                  <ActiveRoleIcon className="size-4 text-purple-500" />
                  <div className="flex-1">
                    <p className="text-xs font-medium">{tRole(activeRole.labelKey)}</p>
                    <p className="text-[11px] text-muted-foreground">{breadcrumb.unit}</p>
                  </div>
                </div>
              </div>
              <DropdownMenuSeparator />
              <DropdownMenuItem
                className="gap-2"
                onClick={() => {
                  beginNavigationFeedback("admin-settings");
                  router.push("/admin/settings");
                }}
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
        currentRole="admin"
        identity={identity}
      />
      <LogoutOverlay show={loggingOut} />
    </>
  );
}
