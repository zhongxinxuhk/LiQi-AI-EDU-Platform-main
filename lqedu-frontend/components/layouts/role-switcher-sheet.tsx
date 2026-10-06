"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type { ElementType } from "react";
import { useRouter } from "@/lib/navigation";
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";
import { beginNavigationFeedback, endNavigationFeedback } from "@/lib/navigation-feedback";
import type { UserRole } from "@/shared/types/auth";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { formatIdentityLine, getActiveIdentityOption, getIdentityOptions } from "@/lib/auth/user-display";
import { getTranslations } from "@/lib/static-translations";
import {
  ArrowRight,
  Building2,
  Check,
  GraduationCap,
  LoaderCircle,
  RefreshCw,
  Shield,
} from "lucide-react";

export type SwitchableRole = Extract<UserRole, "student" | "teacher" | "admin">;

type RoleMeta = {
  id: SwitchableRole;
  labelKey: string;
  icon: ElementType;
  color: string;
  bg: string;
  border: string;
};

export const ROLE_OPTIONS: Record<SwitchableRole, RoleMeta> = {
  student: {
    id: "student",
    labelKey: "roleStudent",
    icon: GraduationCap,
    color: "text-purple-600 dark:text-purple-300",
    bg: "bg-purple-50 dark:bg-purple-950/40",
    border: "border-purple-200 dark:border-purple-800",
  },
  teacher: {
    id: "teacher",
    labelKey: "roleTeacher",
    icon: Building2,
    color: "text-violet-600 dark:text-violet-300",
    bg: "bg-violet-50 dark:bg-violet-950/40",
    border: "border-violet-200 dark:border-violet-800",
  },
  admin: {
    id: "admin",
    labelKey: "roleAdmin",
    icon: Shield,
    color: "text-fuchsia-600 dark:text-fuchsia-300",
    bg: "bg-fuchsia-50 dark:bg-fuchsia-950/40",
    border: "border-fuchsia-200 dark:border-fuchsia-800",
  },
};

const ROLES = Object.values(ROLE_OPTIONS);
const ROLE_SWITCH_FALLBACK_MS = 1200;

type SelectRoleResponse = {
  message?: string;
  redirectTo?: string;
};

type RoleSwitcherSheetProps = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  currentRole: SwitchableRole;
  identity: AuthenticatedIdentity | null;
};

export function RoleSwitcherSheet({
  open,
  onOpenChange,
  currentRole,
  identity,
}: RoleSwitcherSheetProps) {
  const t = getTranslations("Common.roleSwitcher");
  const router = useRouter();
  const roleRedirectTimerRef = useRef<number | null>(null);
  const [pendingRole, setPendingRole] = useState<SwitchableRole | null>(null);
  const [pendingIdentityId, setPendingIdentityId] = useState<string | null>(null);
  const [error, setError] = useState("");
  const identityOptions = getIdentityOptions(identity);
  const activeIdentity = getActiveIdentityOption(identity);
  const activeIdentityId = identity?.profile?.activeIdentityId ?? "profile";
  const availableRoles = ROLES.filter((role) => identity?.roles.includes(role.id) ?? role.id === currentRole);
  const switching = pendingRole !== null || pendingIdentityId !== null;

  const clearRoleRedirectTimer = useCallback(() => {
    if (roleRedirectTimerRef.current) {
      window.clearTimeout(roleRedirectTimerRef.current);
      roleRedirectTimerRef.current = null;
    }
  }, []);

  const replaceRoleRouteWithFallback = useCallback((destination: string) => {
    router.replace(destination);
    router.refresh();

    roleRedirectTimerRef.current = window.setTimeout(() => {
      const target = new URL(destination, window.location.origin);
      if (window.location.pathname !== target.pathname || window.location.search !== target.search) {
        window.location.replace(target.href);
      }
    }, ROLE_SWITCH_FALLBACK_MS);
  }, [router]);

  useEffect(() => clearRoleRedirectTimer, [clearRoleRedirectTimer]);

  async function switchIdentity(identityId: string) {
    if (!identity || identityId === activeIdentityId) {
      onOpenChange(false);
      return;
    }

    setPendingIdentityId(identityId);
    setError("");
    beginNavigationFeedback("identity-switch");

    try {
      const response = await fetch("/api/auth/me", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({
          displayNameZh: identity.profile?.displayNameZh,
          displayNameEn: identity.profile?.displayNameEn,
          avatarUrl: identity.profile?.avatarUrl,
          mobile: identity.profile?.mobile,
          email: identity.profile?.email,
          departmentInfo: identity.profile?.departmentInfo,
          identityNumber: identity.profile?.identityNumber,
          schoolName: identity.profile?.schoolName,
          collegeName: identity.profile?.collegeName,
          majorName: identity.profile?.majorName,
          activeIdentityId: identityId,
          externalProfiles: identity.externalIdentities?.map((item) => ({
            identityId: item.id,
            identityNumber: item.identityNumber,
            schoolName: item.schoolName,
            collegeName: item.collegeName,
            majorName: item.majorName,
          })),
        }),
      });
      const body = await response.json().catch(() => ({
        message: t("identitySwitchFailed"),
      }));

      if (!response.ok) {
        throw new Error(body.message ?? t("identitySwitchFailed"));
      }

      onOpenChange(false);
      router.refresh();
      window.setTimeout(() => endNavigationFeedback("identity-switch"), 650);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("identitySwitchFailed"));
      endNavigationFeedback("identity-switch");
    } finally {
      setPendingIdentityId(null);
    }
  }

  async function switchRole(role: SwitchableRole) {
    if (role === currentRole) {
      onOpenChange(false);
      return;
    }

    setPendingRole(role);
    setError("");
    beginNavigationFeedback("role-switch");

    try {
      const response = await fetch("/api/auth/select-role", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({ role }),
      });
      const body = await response.json().catch(() => ({
        message: t("roleSwitchFailed"),
      })) as SelectRoleResponse;

      if (!response.ok) {
        throw new Error(body.message ?? t("roleSwitchFailed"));
      }

      onOpenChange(false);
      replaceRoleRouteWithFallback(body.redirectTo ?? `/${role}/dashboard`);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("roleSwitchFailed"));
      setPendingRole(null);
      clearRoleRedirectTimer();
      endNavigationFeedback("role-switch");
    }
  }

  function handleOpenChange(nextOpen: boolean) {
    onOpenChange(nextOpen);
    if (!nextOpen) {
      setError("");
      setPendingRole(null);
      setPendingIdentityId(null);
      clearRoleRedirectTimer();
    }
  }

  return (
    <Sheet open={open} onOpenChange={handleOpenChange}>
      <SheetContent side="right" className="role-switcher-sheet w-full gap-0 overflow-hidden border-l-0 sm:max-w-[480px]">
        <SheetHeader className="role-switcher-header px-6 py-6">
          <div className="flex items-center gap-3 pr-8">
            <span className="role-switcher-title-icon">
              <RefreshCw className="size-5 shrink-0" />
            </span>
            <div className="min-w-0">
              <SheetTitle className="text-xl font-semibold tracking-normal">{t("title")}</SheetTitle>
            </div>
          </div>
        </SheetHeader>

        <div className="role-switcher-body flex-1 space-y-5 overflow-y-auto px-6 py-5">
          {switching && (
            <div className="role-switcher-progress rounded-xl border border-primary/20 bg-primary/5 px-3 py-2 text-xs text-primary">
              <div className="flex items-center gap-2">
                <LoaderCircle className="size-3.5 animate-spin" />
                <span>{pendingRole ? t("switchingRole") : t("switchingIdentity")}</span>
              </div>
            </div>
          )}

          <div className="role-switcher-current rounded-2xl border p-4">
            <div className="flex items-center justify-between gap-4">
              <div className="flex min-w-0 items-center gap-3">
                <span className="role-switcher-current-icon">
                  <Building2 className="size-5" />
                </span>
                <div className="min-w-0">
                  <p className="text-[12px] font-medium text-muted-foreground">{t("currentIdentity")}</p>
                  <p className="mt-1 truncate text-base font-semibold">{activeIdentity?.schoolName || t("noSchool")}</p>
                  <p className="mt-0.5 truncate text-xs text-muted-foreground">{formatIdentityLine(activeIdentity)}</p>
                </div>
              </div>
              <Badge variant="secondary" className="shrink-0 rounded-full px-2.5 py-1 text-[11px]">{t("current")}</Badge>
            </div>
          </div>

          <section className="space-y-2.5">
            <div className="flex items-center justify-between">
              <p className="text-xs font-semibold text-muted-foreground">{t("selectIdentity")}</p>
              <span className="text-[11px] text-muted-foreground/70">{t("identityCount", { count: identityOptions.length })}</span>
            </div>
            <div className="flex flex-col gap-4">
              {identityOptions.map((option) => {
                const isActive = activeIdentity?.id === option.id;
                const isPending = pendingIdentityId === option.id;
                return (
                  <button
                    key={option.id}
                    type="button"
                    disabled={pendingIdentityId !== null || pendingRole !== null}
                    onClick={() => void switchIdentity(option.id)}
                    className={cn(
                      "role-switcher-option min-h-[78px] w-full rounded-xl border p-4 text-left transition-all disabled:cursor-not-allowed disabled:opacity-70",
                      isActive ? "is-active" : "hover:border-primary/30 hover:bg-accent/50",
                      isPending && "is-pending"
                    )}
                  >
                    <div className="flex items-center justify-between gap-3">
                      <div className="min-w-0">
                        <div className="flex min-w-0 items-center gap-2">
                          <span className="truncate text-sm font-semibold">{option.schoolName || option.providerLabel}</span>
                          <Badge variant="outline" className="shrink-0 rounded-full px-2 text-[10px]">{option.providerLabel}</Badge>
                        </div>
                        <p className="mt-1 truncate text-xs text-muted-foreground">{formatIdentityLine(option)}</p>
                      </div>
                      {isActive ? (
                        <Badge variant="default" className="shrink-0 rounded-full px-2 py-1 text-[10px]">
                          <Check className="mr-0.5 size-3" />
                          {t("current")}
                        </Badge>
                      ) : (
                        <span className="inline-flex shrink-0 items-center gap-1 text-xs font-medium text-primary">
                          {isPending ? <LoaderCircle className="size-3 animate-spin" /> : <ArrowRight className="size-3.5" />}
                          {isPending ? t("switching") : t("switch")}
                        </span>
                      )}
                    </div>
                  </button>
                );
              })}
            </div>
          </section>

          <section className="space-y-2.5">
            <div className="flex items-center justify-between">
              <p className="text-xs font-semibold text-muted-foreground">{t("selectRole")}</p>
            </div>
            <div className="flex flex-col">
              {availableRoles.map((role, index) => {
                const Icon = role.icon;
                const isActive = currentRole === role.id;
                const isPending = pendingRole === role.id;

                return (
                  <button
                    key={role.id}
                    type="button"
                    disabled={pendingRole !== null || pendingIdentityId !== null}
                    onClick={() => void switchRole(role.id)}
                    className={cn(
                      "role-switcher-role group min-h-20 w-full rounded-2xl border p-4 text-left transition-all disabled:cursor-not-allowed disabled:opacity-70",
                      isActive ? "is-active" : "hover:border-primary/30 hover:bg-accent/50",
                      isPending && "is-pending"
                    )}
                    style={{ marginTop: index === 0 ? 0 : 28 }}
                  >
                    <div className="flex items-center gap-3">
                      <div
                        className={cn(
                          "role-switcher-role-icon flex size-11 shrink-0 items-center justify-center rounded-xl transition-transform group-hover:scale-105",
                          isActive ? role.bg : "bg-muted"
                        )}
                      >
                        <Icon className={cn("size-5", isActive ? role.color : "text-muted-foreground")} />
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="flex min-w-0 items-center gap-2">
                          <span className="truncate text-base font-semibold">{t(role.labelKey)}</span>
                          {isActive && (
                            <Badge variant="default" className="shrink-0 rounded-full px-2 py-1 text-[10px]">
                              <Check className="mr-0.5 size-3" />
                              {t("current")}
                            </Badge>
                          )}
                        </div>
                      </div>
                      {!isActive && (
                        <span className="inline-flex shrink-0 items-center gap-1 text-xs font-medium text-primary opacity-80 transition-opacity group-hover:opacity-100">
                          {isPending ? <LoaderCircle className="size-3 animate-spin" /> : <ArrowRight className="size-3.5" />}
                          {isPending ? t("entering") : t("switch")}
                        </span>
                      )}
                    </div>
                  </button>
                );
              })}
            </div>
          </section>

          {error && (
            <p className="rounded-xl border border-destructive/30 bg-destructive/10 px-3 py-2 text-xs text-destructive">
              {error}
            </p>
          )}
        </div>
      </SheetContent>
    </Sheet>
  );
}
