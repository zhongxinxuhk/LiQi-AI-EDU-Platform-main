"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Shield, GraduationCap, BookOpen, Info, RefreshCw, Users } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

/**
 * 角色权限（真实数据）。
 *
 * <p>对应方案文档 §4.1 A 类「管理·角色权限」：后端 {@code AuthRole} 枚举
 * 只有 <b>student / teacher / admin</b> 三种角色，人数通过
 * {@code GET /api/admin/iam/users?role=xxx&pageSize=1} 的 {@code total} 字段聚合。
 *
 * <p>与原写死版本的差异（接线即纠错）：原 mock 的第 4 个角色
 * <b>「科研人员」（42 人）在系统中并不存在</b>，属凭空编造，已删除。
 * 原 mock 的「权限点」列表（用户管理 / 课程管理 / 数据集管理 …）后端
 * <b>没有角色-权限目录接口</b>，因此不再展示假权限点，改为显式标注「未接入」。
 */
type RoleKey = "admin" | "teacher" | "student";

type UserPage = {
  items: unknown[];
  total: number;
};

type RoleMeta = {
  key: RoleKey;
  nameKey: string;
  descKey: string;
  icon: typeof Shield;
  tone: string;
};

/** 与后端 AuthRole 枚举一一对应，不多不少。 */
const ROLE_META: RoleMeta[] = [
  {
    key: "admin",
    nameKey: "roleAdmin",
    descKey: "roleAdminDesc",
    icon: Shield,
    tone: "bg-purple-100 text-purple-600 dark:bg-purple-950",
  },
  {
    key: "teacher",
    nameKey: "roleTeacher",
    descKey: "roleTeacherDesc",
    icon: BookOpen,
    tone: "bg-blue-100 text-blue-600 dark:bg-blue-950",
  },
  {
    key: "student",
    nameKey: "roleStudent",
    descKey: "roleStudentDesc",
    icon: GraduationCap,
    tone: "bg-teal-100 text-teal-600 dark:bg-teal-950",
  },
];

export function RolesContent() {
  const t = getTranslations("Admin.roles");
  const [counts, setCounts] = useState<Record<RoleKey, number | null>>({
    admin: null,
    teacher: null,
    student: null,
  });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const settled = await Promise.allSettled(
        ROLE_META.map(async (role) => {
          const response = await fetch(
            `/api/admin/iam/users?role=${role.key}&pageSize=1`,
            { cache: "no-store", credentials: "include" },
          );
          const body: UserPage | { message?: string } = await response.json();
          if (!response.ok) {
            throw new Error((body as { message?: string }).message ?? t("loadOneFailed"));
          }
          const page = body as UserPage;
          return typeof page.total === "number" ? page.total : 0;
        }),
      );

      const next = { admin: null, teacher: null, student: null } as Record<RoleKey, number | null>;
      let failed = 0;
      settled.forEach((result, index) => {
        const key = ROLE_META[index].key;
        if (result.status === "fulfilled") {
          next[key] = result.value;
        } else {
          next[key] = null;
          failed += 1;
        }
      });
      setCounts(next);

      if (failed === ROLE_META.length) {
        setError(t("loadAllFailed"));
      } else if (failed > 0) {
        setError(t("loadPartialFailed"));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadAllFailed"));
    } finally {
      setLoading(false);
    }
  }, [t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const totalUsers = ROLE_META.reduce((sum, role) => sum + (counts[role.key] ?? 0), 0);
  const hasAnyCount = ROLE_META.some((role) => counts[role.key] !== null);

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">
            {t("subtitle")}
            {hasAnyCount && !loading ? t("subtitleCount", { total: totalUsers }) : ""}
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Badge variant="secondary" className="text-[10px]">{t("builtinBadge")}</Badge>
          <Button variant="outline" className="gap-2" onClick={() => void load()} disabled={loading}>
            <RefreshCw className={`size-4${loading ? " animate-spin" : ""}`} /> {t("refresh")}
          </Button>
        </div>
      </div>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      {/* 说明：角色为系统内置枚举，且权限矩阵未接入 */}
      <div className="flex items-start gap-3 rounded-lg border border-blue-200 bg-blue-50 px-4 py-3 text-sm text-blue-800">
        <Info className="mt-0.5 size-4 shrink-0" />
        <div className="space-y-1">
          <p>
            {t("infoRolePrefix")} <code className="rounded bg-blue-100 px-1">AuthRole</code> {t("infoRoleSuffix")}
          </p>
          <p>
            <b>{t("infoMatrixBold")}</b>{t("infoMatrixRest")}
          </p>
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        {ROLE_META.map((role) => {
          const Icon = role.icon;
          const count = counts[role.key];
          return (
            <Card key={role.key}>
              <CardContent className="p-5">
                <div className="flex items-start justify-between">
                  <div className="flex items-center gap-3">
                    <div className={`flex size-10 items-center justify-center rounded-xl ${role.tone}`}>
                      <Icon className="size-5" />
                    </div>
                    <div>
                      <h3 className="text-sm font-semibold">{t(role.nameKey)}</h3>
                      <p className="text-xs text-muted-foreground">{t(role.descKey)}</p>
                    </div>
                  </div>
                  <Badge variant="secondary" className="gap-1 text-[10px]">
                    <Users className="size-3" />
                    {loading && count === null ? "…" : count === null ? "—" : t("countUnit", { count })}
                  </Badge>
                </div>

                <div className="mt-4 rounded-lg border border-dashed px-3 py-2">
                  <div className="flex items-center justify-between">
                    <span className="text-xs text-muted-foreground">{t("permissionDetail")}</span>
                    <span className="text-xs font-medium text-muted-foreground">{t("notIntegrated")}</span>
                  </div>
                </div>

                <div className="mt-3 flex items-center justify-between">
                  <span className="text-[11px] text-muted-foreground">
                    {t("roleIdLabel")} <code className="rounded bg-muted px-1">{role.key}</code>
                  </span>
                </div>
              </CardContent>
            </Card>
          );
        })}
      </div>
    </div>
  );
}
