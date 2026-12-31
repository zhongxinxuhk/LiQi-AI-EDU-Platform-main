"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Check, RefreshCw, Shield } from "lucide-react";
import { Link } from "@/lib/navigation";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

interface IamUserItem {
  id: string;
  roles?: string[];
}

const ROLE_DEFINITIONS = [
  {
    code: "ADMIN",
    name: "平台管理员",
    desc: "全平台用户治理、异构算力调度、审计合规与身份源配置权限",
    permissions: ["用户与角色分配", "全局实验与模板", "异构算力弹性调度", "监控告警与审计", "系统身份源配置"],
  },
  {
    code: "TEACHER",
    name: "任课教师",
    desc: "负责课程实验模板维护、评测用例编写、成绩批改与课堂监控",
    permissions: ["实验模板 CRUD", "评测用例配置", "自动评测与人工打分", "课堂实时监控", "教学班成员管理"],
  },
  {
    code: "STUDENT",
    name: "在校学生",
    desc: "参与课程班级、异步启动 Jupyter 实验工作区、提交代码与查看成绩",
    permissions: ["加入教学班", "一键启动实验工作区", "代码提交与自动评测", "个人成绩与轨迹", "账号安全设置"],
  },
];

export function AdminRolesBoard() {
  const [users, setUsers] = useState<IamUserItem[]>([]);
  const [totalUsers, setTotalUsers] = useState(0);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await fetch("/api/admin/iam/users?page=1&pageSize=200", { cache: "no-store" });
      if (res.ok) {
        const json = await res.json();
        const items = Array.isArray(json.items) ? json.items : Array.isArray(json) ? json : [];
        setUsers(items);
        setTotalUsers(typeof json.total === "number" ? json.total : items.length);
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const countsByRole = useMemo(() => {
    const counts: Record<string, number> = { ADMIN: 0, TEACHER: 0, STUDENT: 0 };
    for (const u of users) {
      for (const r of u.roles ?? []) {
        const key = r.toUpperCase();
        if (key in counts) counts[key] += 1;
      }
    }
    return counts;
  }, [users]);

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">角色与权限矩阵</h1>
          <p className="text-sm text-muted-foreground">
            实时统计 IAM 角色分布（共 {totalUsers} 名用户），可在用户管理页按账号动态分配多角色
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新人数
          </Button>
          <Link href="/admin/users">
            <Button size="sm">前往用户分配角色</Button>
          </Link>
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-3">
        {ROLE_DEFINITIONS.map((role) => (
          <Card key={role.code}>
            <CardContent className="p-5">
              <div className="flex items-start justify-between">
                <div className="flex items-center gap-3">
                  <div className="flex size-10 items-center justify-center rounded-xl bg-purple-100 dark:bg-purple-950">
                    <Shield className="size-5 text-purple-600" />
                  </div>
                  <div>
                    <h3 className="text-sm font-semibold">{role.name}</h3>
                    <p className="font-mono text-[11px] text-muted-foreground">{role.code}</p>
                  </div>
                </div>
                <Badge variant="secondary" className="text-xs">
                  {loading ? "…" : `${countsByRole[role.code] ?? 0} 人`}
                </Badge>
              </div>
              <p className="mt-3 text-xs text-muted-foreground">{role.desc}</p>
              <div className="mt-4 flex flex-wrap gap-1.5">
                {role.permissions.map((p) => (
                  <span key={p} className="inline-flex items-center gap-1 rounded-md bg-muted px-2 py-0.5 text-xs">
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
