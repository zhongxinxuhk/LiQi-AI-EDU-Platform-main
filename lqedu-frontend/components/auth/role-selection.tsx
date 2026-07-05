"use client";

import { useState } from "react";
import type { ElementType } from "react";
import { useRouter } from "@/lib/navigation";
import { beginNavigationFeedback, endNavigationFeedback } from "@/lib/navigation-feedback";
import { BookOpen, GraduationCap, LoaderCircle, ShieldCheck } from "lucide-react";
import type { UserRole } from "@/shared/types/auth";

type SelectableRole = Extract<UserRole, "student" | "teacher" | "admin">;

const ROLE_META: Record<SelectableRole, {
  title: string;
  description: string;
  icon: ElementType;
  accent: string;
}> = {
  student: {
    title: "学生端",
    description: "进入课程学习、实验实训、考试和个人学习空间。",
    icon: GraduationCap,
    accent: "text-purple-700 bg-purple-50 border-purple-200",
  },
  teacher: {
    title: "教师端",
    description: "进入课程建设、实验管理、作业批阅和学情监控。",
    icon: BookOpen,
    accent: "text-violet-700 bg-violet-50 border-violet-200",
  },
  admin: {
    title: "管理端",
    description: "进入用户、课程、资源、监控和安全审计后台。",
    icon: ShieldCheck,
    accent: "text-fuchsia-700 bg-fuchsia-50 border-fuchsia-200",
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
    <main className="flex min-h-dvh items-center justify-center bg-[#fbfaf7] px-6 py-10">
      <section className="w-full max-w-3xl">
        <div className="mb-8">
          <p className="text-sm font-semibold text-muted-foreground">LiQi AI EDU Platform</p>
          <h1 className="mt-2 text-3xl font-bold tracking-tight text-foreground">选择本次登录角色</h1>
          <p className="mt-3 text-sm leading-6 text-muted-foreground">
            当前账号拥有多个角色，请选择要进入的工作台。进入系统后可从个人菜单切换其他已授权角色。
          </p>
        </div>

        <div className="grid gap-4 sm:grid-cols-3">
          {roles.map((role) => {
            const meta = ROLE_META[role];
            const Icon = meta.icon;
            const loading = pendingRole === role;

            return (
              <button
                key={role}
                type="button"
                disabled={pendingRole !== null}
                onClick={() => void selectRole(role)}
                className="group flex min-h-52 flex-col rounded-lg border bg-card p-5 text-left shadow-sm transition hover:-translate-y-0.5 hover:border-primary/30 hover:shadow-md disabled:cursor-not-allowed disabled:opacity-70 disabled:hover:translate-y-0"
              >
                <span className={`relative flex size-12 items-center justify-center rounded-lg border ${meta.accent}`}>
                  <Icon className={loading ? "size-6 opacity-25" : "size-6"} />
                  {loading && <LoaderCircle className="absolute size-5 animate-spin" />}
                </span>
                <span className="mt-5 text-lg font-semibold text-foreground">{meta.title}</span>
                <span className="mt-2 flex-1 text-sm leading-6 text-muted-foreground">{meta.description}</span>
                <span className="mt-5 inline-flex h-5 items-center gap-1 text-sm font-semibold text-primary">
                  {loading && <LoaderCircle className="size-3.5 animate-spin" />}
                  {loading ? "正在进入工作台" : "进入工作台"}
                </span>
              </button>
            );
          })}
        </div>

        {error && (
          <p className="mt-5 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
            {error}
          </p>
        )}
      </section>
    </main>
  );
}
