"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { ShieldCheck } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";

/**
 * 等保合规（真实数据，第 5 期）。
 *
 * <p>对应方案文档 §4.2「管理端·等保合规」：新增 {@code sys_compliance_item} 表与
 * 列表 / 汇总接口。检查项与评估结论均来自真实数据源；本批次只建表不灌数据，
 * 写入类能力（检查项配置 / 评估结论更新）尚未接入 —— 表为空即空态，绝不以
 * 「已通过 / 整改中」等虚构结论填充（P0-4 明确：假安全数据风险极高）。
 *
 * <p><b>版式与原版逐块保持一致</b>：同样的标题栏、同样的 4 张统计卡
 * （通过项 / 部分通过 / 整改中 / 合规率）、同样的检查项列表（状态圆点 +
 * 名称 + 分类徽标 + 说明 + 状态徽标）。合规率按「通过项 / 总项数」由真实计数
 * 计算；无检查项时显示「—」，不显示 0%（0% 会被误读为「全不通过」）。
 */
type ComplianceItem = {
  id: string;
  category: string;
  title: string;
  description: string | null;
  status: string;
  sortOrder: number;
  createdAt: string;
  updatedAt: string;
};

type ComplianceSummary = {
  passed: number;
  partial: number;
  inProgress: number;
  total: number;
  ratePercent: number | null;
};

/** 状态 → 展示元数据（静态字面量）；未知状态降级显示原始值，不虚构标签。 */
const STATUS_META: Record<string, { labelKey: string; dot: string; variant: "default" | "secondary" | "outline" }> = {
  PASSED: { labelKey: "statusPassed", dot: "bg-green-500", variant: "default" },
  PARTIAL: { labelKey: "statusPartial", dot: "bg-yellow-500", variant: "secondary" },
  IN_PROGRESS: { labelKey: "statusInProgress", dot: "bg-blue-500", variant: "outline" },
};

/** 分类词表（与后端 CHECK 约束同源）；未知分类降级显示原始值。 */
const CATEGORY_LABEL_KEYS: Record<string, string> = {
  IDENTITY: "catIdentity",
  DATA_SECURITY: "catDataSecurity",
  NETWORK_SECURITY: "catNetworkSecurity",
  LOG_AUDIT: "catLogAudit",
  CONTAINER_SECURITY: "catContainerSecurity",
  COMPLIANCE: "catCompliance",
};

export function ComplianceContent() {
  const t = getTranslations("Admin.compliance");
  const [items, setItems] = useState<ComplianceItem[]>([]);
  const [summary, setSummary] = useState<ComplianceSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [itemsResponse, summaryResponse] = await Promise.all([
        fetch("/api/admin/compliance/items", { cache: "no-store", credentials: "include" }),
        fetch("/api/admin/compliance/summary", { cache: "no-store", credentials: "include" }),
      ]);
      const itemsBody: { items?: ComplianceItem[]; message?: string } = await itemsResponse.json();
      if (!itemsResponse.ok) {
        throw new Error(itemsBody.message ?? t("loadFailed"));
      }
      const summaryBody: ComplianceSummary & { message?: string } = await summaryResponse.json();
      if (!summaryResponse.ok) {
        throw new Error(summaryBody.message ?? t("loadFailed"));
      }
      setItems(Array.isArray(itemsBody.items) ? itemsBody.items : []);
      setSummary(summaryBody);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
      setItems([]);
      setSummary(null);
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

  const stats = [
    { label: t("statPassed"), value: summary ? String(summary.passed) : "—", color: "text-green-600" },
    { label: t("statPartial"), value: summary ? String(summary.partial) : "—", color: "text-yellow-600" },
    { label: t("statInProgress"), value: summary ? String(summary.inProgress) : "—", color: "text-blue-600" },
    {
      label: t("statRate"),
      value: summary ? (summary.ratePercent === null ? "—" : `${summary.ratePercent}%`) : "—",
      color: "",
    },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t("title")}</h1>
        <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
      </div>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      {/* 合规概览 */}
      <div className="grid gap-4 sm:grid-cols-4">
        {stats.map((stat) => (
          <Card key={stat.label}>
            <CardContent className="p-4 text-center">
              <p className={`text-2xl font-bold ${stat.color}`}>{stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      {/* 合规检查项 */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("itemsTitle")}</CardTitle>
        </CardHeader>
        <CardContent>
          {loading ? (
            <p className="py-10 text-center text-sm text-muted-foreground">{t("loading")}</p>
          ) : error ? null : items.length === 0 ? (
            <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
              <ShieldCheck className="mb-3 size-10 opacity-40" />
              <p className="px-6 text-center text-sm">{t("empty")}</p>
            </div>
          ) : (
            <div className="space-y-2">
              {items.map((item) => {
                const meta = STATUS_META[item.status];
                const categoryKey = CATEGORY_LABEL_KEYS[item.category];
                return (
                  <div key={item.id} className="flex items-center gap-4 rounded-lg border p-3">
                    <div className={`size-3 shrink-0 rounded-full ${meta ? meta.dot : "bg-muted-foreground"}`} />
                    <div className="flex-1">
                      <div className="flex items-center gap-2">
                        <span className="text-sm font-medium">{item.title}</span>
                        <Badge variant="outline" className="text-[10px]">
                          {categoryKey ? t(categoryKey) : item.category}
                        </Badge>
                      </div>
                      {item.description && (
                        <p className="text-xs text-muted-foreground">{item.description}</p>
                      )}
                    </div>
                    <Badge variant={meta ? meta.variant : "outline"} className="text-[10px]">
                      {meta ? t(meta.labelKey) : item.status}
                    </Badge>
                  </div>
                );
              })}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
