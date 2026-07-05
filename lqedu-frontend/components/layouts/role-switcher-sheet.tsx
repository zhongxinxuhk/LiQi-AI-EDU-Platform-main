"use client";

import { useState } from "react";
import type { ElementType } from "react";
import { useRouter } from "@/lib/navigation";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";
import { beginNavigationFeedback, endNavigationFeedback } from "@/lib/navigation-feedback";
import type { UserRole } from "@/shared/types/auth";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { formatIdentityLine, getActiveIdentityOption, getIdentityOptions } from "@/lib/auth/user-display";
import {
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
  label: string;
  icon: ElementType;
  color: string;
  bg: string;
  border: string;
};

export const ROLE_OPTIONS: Record<SwitchableRole, RoleMeta> = {
  student: {
    id: "student",
    label: "学生",
    icon: GraduationCap,
    color: "text-purple-600 dark:text-purple-300",
    bg: "bg-purple-50 dark:bg-purple-950/40",
    border: "border-purple-200 dark:border-purple-800",
  },
  teacher: {
    id: "teacher",
    label: "教师",
    icon: Building2,
    color: "text-violet-600 dark:text-violet-300",
    bg: "bg-violet-50 dark:bg-violet-950/40",
    border: "border-violet-200 dark:border-violet-800",
  },
  admin: {
    id: "admin",
    label: "管理员",
    icon: Shield,
    color: "text-fuchsia-600 dark:text-fuchsia-300",
    bg: "bg-fuchsia-50 dark:bg-fuchsia-950/40",
    border: "border-fuchsia-200 dark:border-fuchsia-800",
  },
};

const ROLES = Object.values(ROLE_OPTIONS);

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
  const router = useRouter();
  const [pendingRole, setPendingRole] = useState<SwitchableRole | null>(null);
  const [pendingIdentityId, setPendingIdentityId] = useState<string | null>(null);
  const [error, setError] = useState("");
  const identityOptions = getIdentityOptions(identity);
  const activeIdentity = getActiveIdentityOption(identity);
  const activeIdentityId = identity?.profile?.activeIdentityId ?? "profile";
  const availableRoles = ROLES.filter((role) => identity?.roles.includes(role.id) ?? role.id === currentRole);
  const switching = pendingRole !== null || pendingIdentityId !== null;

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
        message: "展示单位切换失败，请稍后重试。",
      }));

      if (!response.ok) {
        throw new Error(body.message ?? "展示单位切换失败，请稍后重试。");
      }

      onOpenChange(false);
      router.refresh();
      window.setTimeout(() => endNavigationFeedback("identity-switch"), 650);
    } catch (err) {
      setError(err instanceof Error ? err.message : "展示单位切换失败，请稍后重试。");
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
        message: "角色切换失败，请稍后重试。",
      })) as SelectRoleResponse;

      if (!response.ok) {
        throw new Error(body.message ?? "角色切换失败，请稍后重试。");
      }

      onOpenChange(false);
      router.replace(body.redirectTo ?? `/${role}/dashboard`);
      router.refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "角色切换失败，请稍后重试。");
      setPendingRole(null);
      endNavigationFeedback("role-switch");
    }
  }

  function handleOpenChange(nextOpen: boolean) {
    onOpenChange(nextOpen);
    if (!nextOpen) {
      setError("");
      setPendingRole(null);
      setPendingIdentityId(null);
    }
  }

  return (
    <Sheet open={open} onOpenChange={handleOpenChange}>
      <SheetContent side="right" className="w-full sm:max-w-md">
        <SheetHeader>
          <div className="flex items-center gap-2">
            <RefreshCw className="size-5 shrink-0 text-primary" />
            <SheetTitle>切换单位/角色</SheetTitle>
          </div>
          <SheetDescription>
            选择当前展示单位或系统角色。第三方登录身份会保留在账号下，可分别维护学校、院系和学工号。
          </SheetDescription>
        </SheetHeader>

        <div className="flex-1 space-y-3 overflow-y-auto px-4">
          {switching && (
            <div className="rounded-lg border border-primary/20 bg-primary/5 px-3 py-2 text-xs text-primary">
              <div className="flex items-center gap-2">
                <LoaderCircle className="size-3.5 animate-spin" />
                <span>{pendingRole ? "正在切换角色并进入对应工作台" : "正在更新展示单位"}</span>
              </div>
            </div>
          )}

          <div className="rounded-lg border bg-muted/30 p-3">
            <p className="mb-1 text-xs font-medium text-muted-foreground">当前展示单位</p>
            <div className="flex items-center gap-2">
              <Building2 className="size-4 text-primary" />
              <span className="text-sm font-medium">{activeIdentity?.schoolName || "未设置学校"}</span>
            </div>
            <p className="mt-1 text-xs text-muted-foreground">{formatIdentityLine(activeIdentity)}</p>
          </div>

          <p className="pt-2 text-xs font-medium text-muted-foreground">选择展示单位</p>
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
                  "w-full rounded-lg border p-3 text-left transition-all disabled:cursor-not-allowed disabled:opacity-70",
                  isActive ? "border-primary bg-primary/5" : "border-border hover:border-primary/30 hover:bg-accent/50",
                  isPending && "border-primary/40 bg-primary/5 shadow-sm"
                )}
              >
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <div className="flex items-center gap-2">
                      <span className="text-sm font-medium">{option.schoolName || option.providerLabel}</span>
                      <Badge variant="outline" className="text-[10px]">{option.providerLabel}</Badge>
                    </div>
                    <p className="mt-1 text-xs text-muted-foreground">{formatIdentityLine(option)}</p>
                  </div>
                  {isActive ? (
                    <Badge variant="default" className="px-1.5 py-0 text-[10px]">
                      <Check className="mr-0.5 size-3" />
                      当前
                    </Badge>
                  ) : (
                    <span className="mt-1 inline-flex min-w-12 items-center justify-end gap-1 text-xs text-primary">
                      {isPending && <LoaderCircle className="size-3 animate-spin" />}
                      {isPending ? "切换中" : "切换"}
                    </span>
                  )}
                </div>
              </button>
            );
          })}

          <p className="pt-2 text-xs font-medium text-muted-foreground">选择角色</p>
          {availableRoles.map((role) => {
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
                  "group w-full rounded-xl border-2 p-4 text-left transition-all disabled:cursor-not-allowed disabled:opacity-70",
                  isActive
                    ? `${role.border} ${role.bg} shadow-sm`
                    : "border-border hover:border-primary/30 hover:bg-accent/50",
                  isPending && "border-primary/50 bg-primary/5 shadow-sm"
                )}
              >
                <div className="flex items-start gap-3">
                  <div
                    className={cn(
                      "flex size-10 shrink-0 items-center justify-center rounded-lg transition-transform group-hover:scale-105",
                      isActive ? role.bg : "bg-muted"
                    )}
                  >
                    <Icon className={cn("size-5", isActive ? role.color : "text-muted-foreground")} />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <span className="text-sm font-semibold">{role.label}</span>
                      {isActive && (
                        <Badge variant="default" className="px-1.5 py-0 text-[10px]">
                          <Check className="mr-0.5 size-3" />
                          当前
                        </Badge>
                      )}
                    </div>
                    <p className="mt-0.5 text-xs text-muted-foreground">{activeIdentity?.schoolName || "未设置学校"}</p>
                    <p className="mt-0.5 text-[11px] text-muted-foreground/70">{formatIdentityLine(activeIdentity)}</p>
                  </div>
                  {!isActive && (
                    <span className="mt-2 inline-flex min-w-14 items-center justify-end gap-1 text-xs text-primary opacity-0 transition-opacity group-hover:opacity-100 group-disabled:opacity-100">
                      {isPending && <LoaderCircle className="size-3 animate-spin" />}
                      {isPending ? "进入中" : "切换"}
                    </span>
                  )}
                </div>
              </button>
            );
          })}

          {error && (
            <p className="rounded-lg border border-destructive/30 bg-destructive/10 px-3 py-2 text-xs text-destructive">
              {error}
            </p>
          )}
        </div>
      </SheetContent>
    </Sheet>
  );
}
