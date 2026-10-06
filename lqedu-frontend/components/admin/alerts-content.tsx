"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { formatRelativeTime } from "@/lib/relative-time";
import { Bell, BellOff, CheckCircle, Filter, Search } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

/**
 * 告警中心（真实数据，第 5 期）。
 *
 * <p>对应方案文档 §4.1 B 类：新增 {@code sys_alert} 表与
 * {@code GET /api/admin/alerts}（列表 + 过滤）、{@code GET /api/admin/alerts/summary}
 * （统计卡）、{@code POST /api/admin/alerts/{id}/acknowledge}（确认）。
 * 告警数据由监控源在运行期写入，数据源接入属第 7 期；空表呈现为空态，
 * 不以演示数据填充（见方案文档 §六.7）。
 *
 * <p><b>版式与原版逐块保持一致</b>：同样的标题栏与两个能力按钮、同样的 4 张统计卡、
 * 同样的告警行（级别圆点 + 标题 + 来源 · 时间 + 状态徽标 + 确认按钮）。
 * 原版即死控件的处置：搜索框与筛选按钮接到真实过滤（服务器端查询），
 * 「静默规则 / 通知策略」两项能力尚未建表，保持置灰并在 title 说明。
 */
type AlertItem = {
  id: string;
  severity: string;
  title: string;
  source: string;
  status: string;
  handledByName: string | null;
  handleNote: string | null;
  handledAt: string | null;
  createdAt: string | null;
};

type AlertSummary = {
  critical: number;
  warning: number;
  info: number;
  active: number;
  acknowledged: number;
  resolved: number;
};

type AlertPage = {
  items: AlertItem[];
  total: number;
};

/** 与后端 pageSize 上限 [10,100] 对齐；单视图列表，超出时在页脚提示截断。 */
const LIST_LIMIT = 50;
const SEARCH_DEBOUNCE_MS = 300;

/** 状态 → 取词键（静态字面量）。未知状态降级显示原始值，不虚构标签。 */
const STATUS_LABEL_KEYS: Record<string, "statusActive" | "statusAcknowledged" | "statusResolved" | undefined> = {
  ACTIVE: "statusActive",
  ACKNOWLEDGED: "statusAcknowledged",
  RESOLVED: "statusResolved",
};

const SEVERITY_DOT_CLASSES: Record<string, string> = {
  CRITICAL: "bg-red-500",
  WARNING: "bg-yellow-500",
  INFO: "bg-blue-500",
};

export function AlertsContent() {
  const t = getTranslations("Admin.alerts");

  const [summary, setSummary] = useState<AlertSummary | null>(null);
  const [items, setItems] = useState<AlertItem[] | null>(null);
  const [total, setTotal] = useState(0);
  const [listLoading, setListLoading] = useState(true);
  const [error, setError] = useState("");
  const [ackingId, setAckingId] = useState<string | null>(null);

  const [keyword, setKeyword] = useState("");
  const [severity, setSeverity] = useState<string | null>(null);
  const [status, setStatus] = useState<string | null>(null);

  // 过滤变化时快速连发请求，只有最后一次的响应可以落地（避免旧响应覆盖新结果）。
  const listRequestId = useRef(0);

  const loadList = useCallback(async () => {
    const requestId = ++listRequestId.current;
    setListLoading(true);
    setError("");
    try {
      const params = new URLSearchParams({ pageSize: String(LIST_LIMIT) });
      if (severity) params.set("severity", severity);
      if (status) params.set("status", status);
      if (keyword.trim()) params.set("q", keyword.trim());
      const response = await fetch(`/api/admin/alerts?${params.toString()}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body: AlertPage & { message?: string } = await response.json().catch(() => ({}) as never);
      if (requestId !== listRequestId.current) return;
      if (!response.ok) {
        throw new Error(body.message ?? t("loadFailed"));
      }
      setItems(Array.isArray(body.items) ? body.items : []);
      setTotal(typeof body.total === "number" ? body.total : 0);
    } catch (err) {
      if (requestId !== listRequestId.current) return;
      setError(err instanceof Error ? err.message : t("loadFailed"));
      setItems(null);
      setTotal(0);
    } finally {
      if (requestId === listRequestId.current) {
        setListLoading(false);
      }
    }
  }, [keyword, severity, status, t]);

  const loadSummary = useCallback(async () => {
    try {
      const response = await fetch("/api/admin/alerts/summary", {
        cache: "no-store",
        credentials: "include",
      });
      const body: AlertSummary & { message?: string } = await response.json().catch(() => ({}) as never);
      if (!response.ok) {
        throw new Error(body.message ?? t("loadFailed"));
      }
      setSummary(body);
    } catch (err) {
      setSummary(null);
      setError(err instanceof Error ? err.message : t("loadFailed"));
    }
  }, [t]);

  /* 列表随过滤条件防抖重取（首屏也走这里，300ms 后出加载态结果）。 */
  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadList();
    }, SEARCH_DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [loadList]);

  /* 汇总只依赖全量数据，进入页面取一次；确认成功后手动重取。 */
  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadSummary();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadSummary]);

  const handleAcknowledge = async (id: string) => {
    setAckingId(id);
    setError("");
    try {
      const response = await fetch(`/api/admin/alerts/${id}/acknowledge`, {
        method: "POST",
        credentials: "include",
      });
      const body: { message?: string } = await response.json().catch(() => ({}));
      if (!response.ok) {
        throw new Error(body.message ?? t("ackFailed"));
      }
      await Promise.all([loadList(), loadSummary()]);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("ackFailed"));
    } finally {
      setAckingId(null);
    }
  };

  const stats = [
    { label: t("statCritical"), value: summary ? String(summary.critical) : "—", color: "text-red-600", bg: "bg-red-100 dark:bg-red-950" },
    { label: t("statWarning"), value: summary ? String(summary.warning) : "—", color: "text-yellow-600", bg: "bg-yellow-100 dark:bg-yellow-950" },
    { label: t("statInfo"), value: summary ? String(summary.info) : "—", color: "text-blue-600", bg: "bg-blue-100 dark:bg-blue-950" },
    { label: t("statusResolved"), value: summary ? String(summary.resolved) : "—", color: "text-green-600", bg: "bg-green-100 dark:bg-green-950" },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <div className="flex gap-2">
          {/* 原版即死控件；静默规则 / 通知策略所需规则表未在《方案》第 5 期范围内，保持置灰 */}
          <Button variant="outline" className="gap-2" disabled title={t("rulesDisabledHint")}>
            <BellOff className="size-4" /> {t("muteRules")}
          </Button>
          <Button variant="outline" className="gap-2" disabled title={t("rulesDisabledHint")}>
            <Bell className="size-4" /> {t("notifyPolicy")}
          </Button>
        </div>
      </div>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      <div className="grid gap-4 sm:grid-cols-4">
        {stats.map((stat) => (
          <Card key={stat.label}>
            <CardContent className={`p-4 text-center ${stat.bg} rounded-xl`}>
              <p className={`text-2xl font-bold ${stat.color}`}>{stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="text-base">{t("listTitle")}</CardTitle>
          <div className="flex gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input
                placeholder={t("searchPlaceholder")}
                className="h-8 w-48 pl-8 text-xs"
                value={keyword}
                onChange={(event) => setKeyword(event.target.value)}
              />
            </div>
            {/* 原版即死按钮；接到真实过滤（级别 / 状态，服务器端查询） */}
            <DropdownMenu>
              <DropdownMenuTrigger render={<Button variant="outline" size="sm" className="gap-1" />}>
                <Filter className="size-3" /> {t("filter")}
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end">
                <DropdownMenuItem onClick={() => setSeverity(null)}>{t("allSeverities")}</DropdownMenuItem>
                <DropdownMenuItem onClick={() => setSeverity("CRITICAL")}>{t("statCritical")}</DropdownMenuItem>
                <DropdownMenuItem onClick={() => setSeverity("WARNING")}>{t("statWarning")}</DropdownMenuItem>
                <DropdownMenuItem onClick={() => setSeverity("INFO")}>{t("statInfo")}</DropdownMenuItem>
                <DropdownMenuSeparator />
                <DropdownMenuItem onClick={() => setStatus(null)}>{t("allStatuses")}</DropdownMenuItem>
                <DropdownMenuItem onClick={() => setStatus("ACTIVE")}>{t("statusActive")}</DropdownMenuItem>
                <DropdownMenuItem onClick={() => setStatus("ACKNOWLEDGED")}>{t("statusAcknowledged")}</DropdownMenuItem>
                <DropdownMenuItem onClick={() => setStatus("RESOLVED")}>{t("statusResolved")}</DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          </div>
        </CardHeader>
        <CardContent>
          {listLoading && items === null ? (
            <p className="py-10 text-center text-sm text-muted-foreground">{t("loading")}</p>
          ) : items === null ? null : items.length === 0 ? (
            <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
              <Bell className="mb-3 size-10 opacity-40" />
              <p className="px-6 text-center text-sm">{t("empty")}</p>
            </div>
          ) : (
            <>
              <div className="space-y-2">
                {items.map((alert) => {
                  const statusKey = STATUS_LABEL_KEYS[alert.status];
                  return (
                    <div key={alert.id} className="flex items-center gap-4 rounded-lg border p-3">
                      <div
                        className={`size-3 shrink-0 rounded-full ${SEVERITY_DOT_CLASSES[alert.severity] ?? "bg-muted-foreground"}`}
                      />
                      <div className="flex-1">
                        <p className="text-sm font-medium">{alert.title}</p>
                        <p className="text-xs text-muted-foreground">
                          {alert.source}
                          {alert.createdAt ? ` · ${formatRelativeTime(alert.createdAt, t)}` : ""}
                        </p>
                      </div>
                      <Badge
                        variant={
                          alert.status === "ACTIVE"
                            ? "destructive"
                            : alert.status === "ACKNOWLEDGED"
                              ? "secondary"
                              : "outline"
                        }
                        className="text-[10px]"
                      >
                        {statusKey ? t(statusKey) : alert.status}
                      </Badge>
                      {alert.status === "ACTIVE" && (
                        <Button
                          variant="ghost"
                          size="sm"
                          className="gap-1 text-xs"
                          onClick={() => void handleAcknowledge(alert.id)}
                          disabled={ackingId === alert.id}
                        >
                          <CheckCircle className="size-3.5" /> {t("ack")}
                        </Button>
                      )}
                    </div>
                  );
                })}
              </div>
              {total > items.length && (
                <p className="pt-3 text-center text-xs text-muted-foreground">
                  {t("truncated", { limit: LIST_LIMIT, total })}
                </p>
              )}
            </>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
