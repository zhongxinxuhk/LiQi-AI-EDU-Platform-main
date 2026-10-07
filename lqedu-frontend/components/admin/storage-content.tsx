"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { AlertCircle, HardDrive, Loader2, RefreshCw, Settings } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { NotIntegratedNote } from "@/components/student/preference-feedback";

/**
 * 存储管理（真实数据，第 7 期子束 1）。
 *
 * <p>对应方案文档 §4.3 C 类「管理·存储管理」：新增 {@code sys_storage_bucket}
 * 预留表（按 bucket 维度）与只读总览接口 {@code GET /api/admin/resources/storage}。
 * MinIO 数据源未接入前，本页把「未接入」声明原样呈现，空表即空态，
 * 绝不以演示存储池（原版 MinIO / PVC / Harbor / PostgreSQL 4 条）填充。
 *
 * <p><b>版式与原版逐块保持一致</b>：同样的标题栏与刷新按钮（原版即死控件，
 * 保留置灰 + title）、同样的 4 张统计卡（总容量 / 已使用 / 可用 / 使用率）、
 * 同样的存储行（图标 + 名称 + 说明 + 已用 / 总量 + 徽标 + 进度条 + 设置钮置灰）。
 * 相对原版只保留接线必需的状态分支（加载中 / 失败重试 / 空态）。
 *
 * <p>未知值一律显示「—」而非 0：字节数为 null 的桶不参与汇总推导，
 * 无任何容量信息时统计卡显示「—」（0B 会被误读为「存储为空」）。
 */
type StorageBucket = {
  id: string;
  bucketName: string;
  displayName: string | null;
  totalBytes: number | null;
  usedBytes: number | null;
  objectCount: number | null;
  updatedAt: string;
};

type StorageSummary = {
  totalBytes: number;
  usedBytes: number;
  availableBytes: number;
  usagePercent: number | null;
};

type StorageOverview = {
  buckets: StorageBucket[];
  summary: StorageSummary;
  notIntegrated: string[];
};

/** 字节数格式化：null → 「—」（未知 != 0）；1024 进制，保留 1 位小数并去尾零。 */
function formatBytes(bytes: number | null): string {
  if (bytes === null) {
    return "—";
  }
  const units = ["B", "KB", "MB", "GB", "TB", "PB"];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  const text = unit === 0 ? String(Math.round(value)) : value.toFixed(1).replace(/\.0$/, "");
  return `${text}${units[unit]}`;
}

export function StorageContent() {
  const t = getTranslations("Admin.storage");

  const [buckets, setBuckets] = useState<StorageBucket[]>([]);
  const [summary, setSummary] = useState<StorageSummary | null>(null);
  const [notIntegrated, setNotIntegrated] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/admin/resources/storage", {
        cache: "no-store",
        credentials: "include",
      });
      const body: StorageOverview & { message?: string } = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadFailed"));
      }
      setBuckets(Array.isArray(body.buckets) ? body.buckets : []);
      setSummary(body.summary ?? null);
      setNotIntegrated(Array.isArray(body.notIntegrated) ? body.notIntegrated : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
      setBuckets([]);
      setSummary(null);
      setNotIntegrated([]);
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

  // 无桶 = MinIO 未接入；有桶但无任何容量信息（totalBytes 为 0）时同样显示「—」。
  const s = summary !== null && summary.totalBytes > 0 ? summary : null;
  const stats = [
    { label: t("statTotal"), value: s ? formatBytes(s.totalBytes) : "—", color: "text-blue-600" },
    { label: t("statUsed"), value: s ? formatBytes(s.usedBytes) : "—", color: "text-orange-600" },
    { label: t("statAvailable"), value: s ? formatBytes(s.availableBytes) : "—", color: "text-green-600" },
    {
      label: t("statUsage"),
      value: s && s.usagePercent !== null ? `${s.usagePercent}%` : "—",
      color: "text-purple-600",
    },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        {/* 原版即死控件；MinIO 未接入前「刷新存储状态」无真实数据源，保留置灰 */}
        <Button variant="outline" className="gap-2" disabled title={t("refreshDisabledHint")}>
          <RefreshCw className="size-4" /> {t("refresh")}
        </Button>
      </div>

      {/* 存储概览：空表 / 失败时显示「—」 */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {stats.map((stat) => (
          <Card key={stat.label}>
            <CardContent className="p-4 text-center">
              <p className={`text-2xl font-bold ${stat.color}`}>{stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      {/* 存储桶列表（加载 / 错误不伪装空态 / 空态 / 真实行） */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("poolsTitle")}</CardTitle>
        </CardHeader>
        <CardContent>
          {loading ? (
            <div className="flex items-center justify-center gap-2 py-10 text-sm text-muted-foreground">
              <Loader2 className="size-4 animate-spin" />
              {t("loading")}
            </div>
          ) : error ? (
            <div className="flex flex-col items-center gap-3 py-8">
              <div className="flex items-center gap-2 text-sm text-destructive">
                <AlertCircle className="size-4" />
                {error}
              </div>
              <Button variant="outline" size="sm" onClick={() => void load()}>
                {t("retry")}
              </Button>
            </div>
          ) : buckets.length === 0 ? (
            <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
              <HardDrive className="mb-3 size-10 opacity-40" />
              <p className="px-6 text-center text-sm">{t("empty")}</p>
            </div>
          ) : (
            <div className="space-y-4">
              {buckets.map((bucket) => {
                const usage =
                  bucket.totalBytes !== null && bucket.totalBytes > 0 && bucket.usedBytes !== null
                    ? Math.min(100, Math.round((bucket.usedBytes * 100) / bucket.totalBytes))
                    : null;
                return (
                  <div key={bucket.id} className="rounded-lg border p-4">
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-3">
                        <HardDrive className="size-5 text-primary" />
                        <div>
                          <p className="text-sm font-medium">{bucket.bucketName}</p>
                          {bucket.displayName && (
                            <p className="text-xs text-muted-foreground">{bucket.displayName}</p>
                          )}
                        </div>
                      </div>
                      <div className="flex items-center gap-4 text-sm">
                        <span className="text-muted-foreground">
                          {formatBytes(bucket.usedBytes)} / {formatBytes(bucket.totalBytes)}
                        </span>
                        <Badge
                          variant={usage === null ? "outline" : usage > 80 ? "destructive" : "secondary"}
                          className="text-[10px]"
                        >
                          {usage === null ? "—" : `${usage}%`}
                        </Badge>
                        {/* 原版即死控件；存储桶运维属「未接入」能力，保留置灰 */}
                        <Button variant="ghost" size="icon" className="size-7" disabled title={t("poolSettingsDisabledHint")}>
                          <Settings className="size-3.5" />
                        </Button>
                      </div>
                    </div>
                    {usage !== null && (
                      <div className="mt-3 h-2 w-full overflow-hidden rounded-full bg-muted">
                        <div
                          className={`h-full rounded-full ${usage > 80 ? "bg-red-500" : usage > 60 ? "bg-orange-500" : "bg-blue-500"}`}
                          style={{ width: `${usage}%` }}
                        />
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </CardContent>
      </Card>

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}