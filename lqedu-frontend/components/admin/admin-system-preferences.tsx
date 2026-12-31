"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Shield, Palette, Activity, RefreshCw, ExternalLink, CheckCircle2, AlertCircle } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { useTheme } from "@/components/providers/theme-provider";
import { cn } from "@/lib/utils";

interface AdminDashboardSnapshot {
  updatedAt?: string;
  sources?: Record<string, boolean>;
  summary?: {
    totalUsers?: number;
    activeClasses?: number;
    labTemplates?: number;
    activeWorkspaces?: number;
    auditEvents?: number;
  };
}

const SERVICE_LABELS: Record<string, string> = {
  iam: "身份认证 (IAM)",
  academic: "教务服务 (Academic)",
  lab: "实训服务 (Lab)",
  audit: "审计服务 (Audit)",
  scheduler: "调度服务 (Scheduler)",
};

export function AdminSystemPreferences() {
  const { theme, setTheme } = useTheme();
  const [snapshot, setSnapshot] = useState<AdminDashboardSnapshot | null>(null);
  const [loading, setLoading] = useState(true);

  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/dashboard/admin", { cache: "no-store" });
        if (res.ok && active) {
          setSnapshot((await res.json()) as AdminDashboardSnapshot);
        }
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const handleRefresh = () => {
    setLoading(true);
    setRefreshTick((t) => t + 1);
  };

  const sources = snapshot?.sources ?? {};
  const sourceEntries = Object.entries(sources);

  return (
    <div className="space-y-6">
      {/* 平台运行基线与服务连通性 */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Activity className="size-4 text-primary" />
            平台运行基线与服务连通性
          </CardTitle>
          <div className="flex items-center gap-2">
            <Button variant="outline" size="sm" className="h-7 gap-1 text-xs" onClick={handleRefresh} disabled={loading}>
              <RefreshCw className={cn("size-3", loading && "animate-spin")} />
              探测
            </Button>
            <Link href="/admin/monitoring">
              <Button variant="ghost" size="sm" className="h-7 gap-1 text-xs">
                监控中心 <ExternalLink className="size-3" />
              </Button>
            </Link>
          </div>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {sourceEntries.length === 0 ? (
              <p className="col-span-full text-xs text-muted-foreground">
                {loading ? "正在检测核心微服务连通状态..." : "暂未获取到微服务健康状态"}
              </p>
            ) : (
              sourceEntries.map(([key, ok]) => (
                <div key={key} className="flex items-center justify-between rounded-lg border px-3 py-2.5">
                  <span className="text-xs font-medium">{SERVICE_LABELS[key] || key}</span>
                  <Badge variant={ok ? "default" : "destructive"} className="gap-1 text-[10px]">
                    {ok ? <CheckCircle2 className="size-3" /> : <AlertCircle className="size-3" />}
                    {ok ? "正常" : "异常"}
                  </Badge>
                </div>
              ))
            )}
          </div>

          <div className="grid gap-3 rounded-lg border bg-muted/20 p-3 text-xs sm:grid-cols-2">
            <div>
              <p className="font-medium text-foreground">登录与传输安全基线</p>
              <p className="mt-0.5 text-muted-foreground">
                已启用国密 SM2 非对称加密（sm-crypto-v2 ↔ BouncyCastle 1.87）、HttpOnly JWT 会话与 W3C TraceContext 链路追踪。
              </p>
            </div>
            <div>
              <p className="font-medium text-foreground">全局基础设施与数据源编排</p>
              <p className="mt-0.5 text-muted-foreground">
                数据库连接、全局身份提供商模板、飞书 Webhook 告警与 SLO 规则由基座控制台（Console :8088）统一托管与下发。
              </p>
            </div>
          </div>
        </CardContent>
      </Card>

      {/* 安全审计快捷入口 */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Shield className="size-4 text-primary" />
            安全合规与审计治理
          </CardTitle>
        </CardHeader>
        <CardContent className="flex flex-wrap items-center justify-between gap-3">
          <div className="text-xs text-muted-foreground">
            当前已归集审计日志{" "}
            <span className="font-semibold text-foreground">{snapshot?.summary?.auditEvents ?? 0}</span> 条，
            管理账号{" "}
            <span className="font-semibold text-foreground">{snapshot?.summary?.totalUsers ?? 0}</span> 个。
          </div>
          <div className="flex items-center gap-2">
            <Link href="/admin/security/audit">
              <Button variant="outline" size="sm" className="text-xs">
                查看审计日志
              </Button>
            </Link>
            <Link href="/admin/security/compliance">
              <Button variant="outline" size="sm" className="text-xs">
                合规基线核验
              </Button>
            </Link>
          </div>
        </CardContent>
      </Card>

      {/* 真实主题外观切换 */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Palette className="size-4 text-primary" />
            界面外观主题
          </CardTitle>
        </CardHeader>
        <CardContent className="flex flex-wrap items-center justify-between gap-3">
          <p className="text-xs text-muted-foreground">
            实时切换当前浏览器的浅色 / 深色 / 跟随系统主题偏好并自动持久化
          </p>
          <div className="flex gap-2">
            {(
              [
                { key: "light", label: "浅色模式" },
                { key: "dark", label: "深色模式" },
                { key: "system", label: "跟随系统" },
              ] as const
            ).map((opt) => (
              <Button
                key={opt.key}
                variant={theme === opt.key ? "default" : "outline"}
                size="sm"
                onClick={() => setTheme(opt.key)}
              >
                {opt.label}
              </Button>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
