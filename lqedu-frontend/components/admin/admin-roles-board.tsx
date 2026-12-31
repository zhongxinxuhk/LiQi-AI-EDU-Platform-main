"use client";

import { useEffect, useState } from "react";
import { Check, RefreshCw, Shield } from "lucide-react";
import { Link } from "@/lib/navigation";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

interface RoleSummaryDto {
  role: string;
  name: string;
  description: string;
  totalUsers: number;
  activeUsers: number;
  frozenUsers: number;
  permissions: string[];
}

const FALLBACK_ROLES: RoleSummaryDto[] = [
  {
    role: "admin",
    name: "平台管理员",
    description: "拥有租户用户治理、教务统筹、算力调度、审计合规与全局系统配置权限。",
    totalUsers: 0,
    activeUsers: 0,
    frozenUsers: 0,
    permissions: ["iam:user:manage", "iam:idp:config", "academic:manage", "compute:manage", "audit:read"],
  },
  {
    role: "teacher",
    name: "授课教师",
    description: "负责教学班级管理、课程与实验模板发布、课堂巡检与学生作品批改。",
    totalUsers: 0,
    activeUsers: 0,
    frozenUsers: 0,
    permissions: ["academic:class:teach", "lab:template:manage", "lab:grade:write", "classroom:monitor"],
  },
  {
    role: "student",
    name: "在校学生",
    description: "可加入教学班级、启动实训容器工作空间、提交实验报告与查看个人成绩。",
    totalUsers: 0,
    activeUsers: 0,
    frozenUsers: 0,
    permissions: ["academic:class:join", "lab:workspace:run", "lab:submission:write", "profile:self"],
  },
];

export function AdminRolesBoard() {
  const [roles, setRoles] = useState<RoleSummaryDto[]>(FALLBACK_ROLES);
  const [loading, setLoading] = useState(true);
  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/admin/iam/roles", { cache: "no-store" });
        if (res.ok) {
          const data = (await res.json()) as RoleSummaryDto[];
          if (active && Array.isArray(data) && data.length > 0) {
            setRoles(data);
            return;
          }
        }
        // Fallback: aggregate from users page when IAM hasn't restarted yet
        const usersRes = await fetch("/api/admin/iam/users?page=1&pageSize=200", { cache: "no-store" });
        if (usersRes.ok && active) {
          const json = (await usersRes.json()) as { items?: Array<{ roles?: string[]; status?: string }> };
          const items = Array.isArray(json.items) ? json.items : [];
          setRoles(
            FALLBACK_ROLES.map((def) => {
              const matched = items.filter((u) => (u.roles ?? []).some((r) => r.toLowerCase() === def.role));
              const activeCount = matched.filter((u) => (u.status ?? "ACTIVE") === "ACTIVE").length;
              return {
                ...def,
                totalUsers: matched.length,
                activeUsers: activeCount,
                frozenUsers: matched.length - activeCount,
              };
            })
          );
        }
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const totalAssigned = roles.reduce((sum, r) => sum + r.totalUsers, 0);

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">角色与权限矩阵</h1>
          <p className="text-sm text-muted-foreground">
            实时对接 IAM 角色治理接口（累计角色授权 {totalAssigned} 人次），可在用户管理页按账号动态分配多角色
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => {
              setLoading(true);
              setRefreshTick((v) => v + 1);
            }}
            disabled={loading}
            className="gap-1.5"
          >
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新统计
          </Button>
          <Link href="/admin/users">
            <Button size="sm">前往用户分配角色</Button>
          </Link>
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-3">
        {roles.map((role) => (
          <Card key={role.role}>
            <CardContent className="p-5">
              <div className="flex items-start justify-between">
                <div className="flex items-center gap-3">
                  <div className="flex size-10 items-center justify-center rounded-xl bg-purple-100 dark:bg-purple-950">
                    <Shield className="size-5 text-purple-600" />
                  </div>
                  <div>
                    <h3 className="text-sm font-semibold">{role.name}</h3>
                    <p className="font-mono text-[11px] uppercase text-muted-foreground">{role.role}</p>
                  </div>
                </div>
                <Badge variant="secondary" className="text-xs">
                  {loading ? "…" : `${role.totalUsers} 人`}
                </Badge>
              </div>
              <p className="mt-3 text-xs text-muted-foreground">{role.description}</p>
              <div className="mt-2 flex items-center gap-3 text-[11px] text-muted-foreground">
                <span>正常：{role.activeUsers}</span>
                <span>冻结：{role.frozenUsers}</span>
              </div>
              <div className="mt-3 flex flex-wrap gap-1.5">
                {role.permissions.map((p) => (
                  <span key={p} className="inline-flex items-center gap-1 rounded-md bg-muted px-2 py-0.5 font-mono text-[11px]">
                    <Check className="size-3 text-green-500" /> {p}
                  </span>
                ))}
              </div>
            </CardContent>
          </Card>
        ))}
      </div>
    </div>
  );
}
