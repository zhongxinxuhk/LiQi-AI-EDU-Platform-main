"use client";

import { useState } from "react";
import type { ElementType } from "react";
import { useRouter } from "@/lib/navigation";
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
  SheetDescription,
} from "@/components/ui/sheet";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";
import type { UserRole } from "@/shared/types/auth";
import {
  Building2,
  Check,
  GraduationCap,
  RefreshCw,
  Shield,
} from "lucide-react";

export type SwitchableRole = Extract<UserRole, "student" | "teacher" | "admin">;

type RoleMeta = {
  id: SwitchableRole;
  label: string;
  unit: string;
  detail: string;
  icon: ElementType;
  color: string;
  bg: string;
  border: string;
};

export const ROLE_OPTIONS: Record<SwitchableRole, RoleMeta> = {
  student: {
    id: "student",
    label: "学生",
    unit: "人工智能学院",
    detail: "2024级 · 计算机科学与技术",
    icon: GraduationCap,
    color: "text-purple-600 dark:text-purple-300",
    bg: "bg-purple-50 dark:bg-purple-950/40",
    border: "border-purple-200 dark:border-purple-800",
  },
  teacher: {
    id: "teacher",
    label: "教师",
    unit: "计算机科学与技术学院",
    detail: "讲师 · 硕士生导师",
    icon: Building2,
    color: "text-violet-600 dark:text-violet-300",
    bg: "bg-violet-50 dark:bg-violet-950/40",
    border: "border-violet-200 dark:border-violet-800",
  },
  admin: {
    id: "admin",
    label: "管理员",
    unit: "系统管理",
    detail: "平台运维 · 超级管理员",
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
};

export function RoleSwitcherSheet({
  open,
  onOpenChange,
  currentRole,
}: RoleSwitcherSheetProps) {
  const router = useRouter();
  const [pendingRole, setPendingRole] = useState<SwitchableRole | null>(null);
  const [error, setError] = useState("");

  async function switchRole(role: SwitchableRole) {
    if (role === currentRole) {
      onOpenChange(false);
      return;
    }

    setPendingRole(role);
    setError("");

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
    }
  }

  function handleOpenChange(nextOpen: boolean) {
    onOpenChange(nextOpen);
    if (!nextOpen) {
      setError("");
      setPendingRole(null);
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
            选择您要进入的身份和单位，切换后将跳转到对应的工作空间。
          </SheetDescription>
        </SheetHeader>

        <div className="flex-1 space-y-3 overflow-y-auto px-4">
          <div className="rounded-lg border bg-muted/30 p-3">
            <p className="mb-1 text-xs font-medium text-muted-foreground">所属单位</p>
            <div className="flex items-center gap-2">
              <Building2 className="size-4 text-primary" />
              <span className="text-sm font-medium">北京大学</span>
            </div>
          </div>

          <p className="pt-2 text-xs font-medium text-muted-foreground">选择角色</p>
          {ROLES.map((role) => {
            const Icon = role.icon;
            const isActive = currentRole === role.id;
            const isPending = pendingRole === role.id;

            return (
              <button
                key={role.id}
                type="button"
                disabled={pendingRole !== null}
                onClick={() => void switchRole(role.id)}
                className={cn(
                  "group w-full rounded-xl border-2 p-4 text-left transition-all disabled:cursor-not-allowed disabled:opacity-70",
                  isActive
                    ? `${role.border} ${role.bg} shadow-sm`
                    : "border-border hover:border-primary/30 hover:bg-accent/50"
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
                    <p className="mt-0.5 text-xs text-muted-foreground">{role.unit}</p>
                    <p className="mt-0.5 text-[11px] text-muted-foreground/70">{role.detail}</p>
                  </div>
                  {!isActive && (
                    <span className="mt-2 text-xs text-primary opacity-0 transition-opacity group-hover:opacity-100">
                      {isPending ? "切换中..." : "切换"}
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

          <div className="flex items-start gap-2 rounded-lg bg-purple-50/60 p-3 dark:bg-purple-950/20">
            <div className="mt-0.5 size-1.5 shrink-0 rounded-full bg-primary" />
            <p className="text-xs text-muted-foreground">
              切换角色后将进入对应身份的工作空间。不同角色拥有不同的功能权限和数据视图。
            </p>
          </div>
        </div>
      </SheetContent>
    </Sheet>
  );
}
