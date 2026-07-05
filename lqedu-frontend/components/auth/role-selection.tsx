"use client";

import Image from "next/image";
import { useState } from "react";
import type { ElementType } from "react";
import { useRouter } from "@/lib/navigation";
import { beginNavigationFeedback, endNavigationFeedback } from "@/lib/navigation-feedback";
import {
  ArrowRight,
  BookOpen,
  CheckCircle2,
  GraduationCap,
  LoaderCircle,
  ShieldCheck,
  Sparkles,
} from "lucide-react";
import type { UserRole } from "@/shared/types/auth";

type SelectableRole = Extract<UserRole, "student" | "teacher" | "admin">;

const ROLE_META: Record<SelectableRole, {
  title: string;
  subtitle: string;
  tag: string;
  icon: ElementType;
  tone: string;
}> = {
  student: {
    title: "学生工作台",
    subtitle: "课程 · 实验 · 考试",
    tag: "Learning",
    icon: GraduationCap,
    tone: "role-login-card-student",
  },
  teacher: {
    title: "教师工作台",
    subtitle: "课程 · 批阅 · 学情",
    tag: "Teaching",
    icon: BookOpen,
    tone: "role-login-card-teacher",
  },
  admin: {
    title: "管理工作台",
    subtitle: "组织 · 资源 · 安全",
    tag: "Admin",
    icon: ShieldCheck,
    tone: "role-login-card-admin",
  },
};

export function RoleSelection({ roles }: { roles: SelectableRole[] }) {
  const router = useRouter();
  const [pendingRole, setPendingRole] = useState<SelectableRole | null>(null);
  const [error, setError] = useState("");

  async function selectRole(role: SelectableRole) {
    setPendingRole(role);
    setError("");
    beginNavigationFeedback("login-role-selection");

    try {
      const response = await fetch("/api/auth/select-role", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({ role }),
      });
      const body = await response.json().catch(() => ({ message: "角色切换失败，请稍后重试。" }));

      if (!response.ok) {
        throw new Error(body.message ?? "角色切换失败，请稍后重试。");
      }

      router.replace(body.redirectTo);
    } catch (err) {
      setError(err instanceof Error ? err.message : "角色切换失败，请稍后重试。");
      setPendingRole(null);
      endNavigationFeedback("login-role-selection");
    }
  }

  return (
    <main className="role-login-page min-h-dvh overflow-hidden px-5 py-6 sm:px-8 lg:px-10">
      <section className="role-login-shell mx-auto grid min-h-[calc(100dvh-3rem)] w-full max-w-6xl items-stretch gap-5 lg:grid-cols-[0.88fr_1.12fr]">
        <aside className="role-login-brand relative flex min-h-[360px] flex-col justify-between overflow-hidden rounded-3xl border p-6 sm:p-8">
          <div className="relative z-10">
            <div className="flex items-center gap-3">
              <div className="role-login-logo-wrap">
                <Image src="/xseclogo.png" alt="LiQi AI EDU" width={52} height={52} className="h-10 w-10 object-contain" priority />
              </div>
              <div className="min-w-0">
                <p className="text-sm font-semibold text-foreground">LiQi AI EDU</p>
                <p className="text-[11px] uppercase tracking-[0.18em] text-muted-foreground">Unified Portal</p>
              </div>
            </div>

            <div className="mt-12 max-w-sm">
              <p className="role-login-eyebrow inline-flex items-center gap-2 rounded-full border px-3 py-1 text-xs font-medium">
                <Sparkles className="size-3.5" />
                身份已验证
              </p>
              <h1 className="mt-5 text-4xl font-semibold leading-tight tracking-tight text-foreground sm:text-5xl">
                选择本次登录角色
              </h1>
            </div>
          </div>

          <div className="relative z-10 grid gap-3 sm:grid-cols-2 lg:grid-cols-1">
            <div className="role-login-status rounded-2xl border px-4 py-3">
              <div className="flex items-center gap-3">
                <CheckCircle2 className="size-5 text-emerald-600" />
                <div>
                  <p className="text-sm font-semibold text-foreground">账号状态正常</p>
                  <p className="text-xs text-muted-foreground">{roles.length} 个可用工作台</p>
                </div>
              </div>
            </div>
            <div className="role-login-status rounded-2xl border px-4 py-3">
              <div className="flex items-center gap-3">
                <ShieldCheck className="size-5 text-primary" />
                <div>
                  <p className="text-sm font-semibold text-foreground">会话安全保护</p>
                  <p className="text-xs text-muted-foreground">HTTP-only Session</p>
                </div>
              </div>
            </div>
          </div>
        </aside>

        <section className="role-login-panel rounded-3xl border p-5 shadow-xl sm:p-7 lg:p-8">
          <div className="flex flex-col gap-3 border-b pb-5 sm:flex-row sm:items-end sm:justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-[0.18em] text-muted-foreground">Workspace Access</p>
              <h2 className="mt-2 text-2xl font-semibold tracking-tight text-foreground">进入工作台</h2>
            </div>
            <div className="flex flex-wrap gap-2">
              {roles.map((role) => (
                <span key={role} className="role-login-chip rounded-full border px-3 py-1 text-xs font-medium">
                  {ROLE_META[role].title.replace("工作台", "")}
                </span>
              ))}
            </div>
          </div>

          <div className="mt-6 grid gap-4">
            {roles.map((role, index) => {
              const meta = ROLE_META[role];
              const Icon = meta.icon;
              const loading = pendingRole === role;
              const disabled = pendingRole !== null;

              return (
                <button
                  key={role}
                  type="button"
                  disabled={disabled}
                  onClick={() => void selectRole(role)}
                  className={`role-login-card ${meta.tone} group relative w-full overflow-hidden rounded-2xl border p-5 text-left transition-all disabled:cursor-not-allowed disabled:opacity-70`}
                  style={{ animationDelay: `${index * 80}ms` }}
                >
                  <span className="role-login-card-glow" aria-hidden="true" />
                  <div className="relative z-10 flex items-center gap-4">
                    <span className="role-login-icon relative flex size-14 shrink-0 items-center justify-center rounded-2xl border">
                      <Icon className={loading ? "size-7 opacity-25" : "size-7"} />
                      {loading && <LoaderCircle className="absolute size-5 animate-spin" />}
                    </span>

                    <span className="min-w-0 flex-1">
                      <span className="flex min-w-0 items-center gap-2">
                        <span className="truncate text-xl font-semibold text-foreground">{meta.title}</span>
                        <span className="role-login-tag rounded-full border px-2 py-0.5 text-[10px] font-semibold uppercase tracking-[0.14em]">
                          {meta.tag}
                        </span>
                      </span>
                      <span className="mt-1 block truncate text-sm text-muted-foreground">{meta.subtitle}</span>
                    </span>

                    <span className="role-login-action inline-flex shrink-0 items-center gap-2 rounded-full px-4 py-2 text-sm font-semibold">
                      {loading ? (
                        <>
                          <LoaderCircle className="size-4 animate-spin" />
                          进入中
                        </>
                      ) : (
                        <>
                          进入
                          <ArrowRight className="size-4 transition-transform group-hover:translate-x-0.5" />
                        </>
                      )}
                    </span>
                  </div>
                </button>
              );
            })}
          </div>

          {error && (
            <p className="mt-5 rounded-2xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
              {error}
            </p>
          )}
        </section>
      </section>
    </main>
  );
}
