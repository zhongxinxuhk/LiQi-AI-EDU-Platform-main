"use client";

import { useEffect, useMemo, useState } from "react";
import { Search, ShieldCheck } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import type { AuditEventType, AuditLogItem, AuditLogPage } from "@/lib/audit-log";

type AuditLogViewerProps = {
  endpoint: string;
  title?: string;
  description?: string;
  showActor?: boolean;
};

export function AuditLogViewer({
  endpoint,
  title = "审计日志",
  description = "登录与关键操作记录。",
  showActor = false,
}: AuditLogViewerProps) {
  const [items, setItems] = useState<AuditLogItem[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [pageSize] = useState(15);
  const [type, setType] = useState<AuditEventType | "">("");
  const [query, setQuery] = useState("");
  const [appliedQuery, setAppliedQuery] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const totalPages = Math.max(Math.ceil(total / pageSize), 1);
  const params = useMemo(() => {
    const search = new URLSearchParams({
      page: String(page),
      pageSize: String(pageSize),
    });
    if (type) search.set("type", type);
    if (appliedQuery.trim()) search.set("q", appliedQuery.trim());
    return search;
  }, [appliedQuery, page, pageSize, type]);

  useEffect(() => {
    const controller = new AbortController();
    async function loadLogs() {
      await Promise.resolve();
      setLoading(true);
      setError("");
      try {
        const response = await fetch(`${endpoint}?${params.toString()}`, {
          cache: "no-store",
          credentials: "include",
          signal: controller.signal,
        });
        const body = await response.json().catch(() => ({ message: "获取审计日志失败。" }));
        if (!response.ok) {
          throw new Error(body.message ?? "获取审计日志失败。");
        }
        // 契约校验：items 非数组会在表格渲染期直接崩页；total 非数字会让分页出现 NaN
        const pageBody = (body ?? {}) as Partial<AuditLogPage>;
        if (!Array.isArray(pageBody.items) || typeof pageBody.total !== "number") {
          throw new Error("审计日志数据格式异常，请联系管理员。");
        }
        setItems(pageBody.items);
        setTotal(pageBody.total);
      } catch (err) {
        if ((err as Error).name !== "AbortError") {
          setError(err instanceof Error ? err.message : "获取审计日志失败。");
        }
      } finally {
        setLoading(false);
      }
    }
    void loadLogs();
    return () => controller.abort();
  }, [endpoint, params]);

  function applySearch() {
    setPage(1);
    setAppliedQuery(query);
  }

  function changeType(nextType: AuditEventType | "") {
    setPage(1);
    setType(nextType);
  }

  return (
    <Card>
      <CardHeader>
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <CardTitle className="flex items-center gap-2 text-base">
              <ShieldCheck className="size-4 text-primary" />
              {title}
            </CardTitle>
            <p className="mt-1 text-sm text-muted-foreground">{description}</p>
          </div>
          <select
            value={type}
            onChange={(event) => changeType(event.target.value as AuditEventType | "")}
            className="h-9 rounded-md border bg-background px-3 text-sm"
          >
            <option value="">全部类型</option>
            <option value="LOGIN">登录日志</option>
            <option value="OPERATION">操作日志</option>
          </select>
        </div>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="flex gap-2">
          <div className="relative flex-1">
            <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === "Enter") applySearch();
              }}
              placeholder="搜索用户、操作、路径..."
              className="h-9 pl-9"
            />
          </div>
          <Button type="button" variant="outline" size="sm" onClick={applySearch}>搜索</Button>
        </div>

        {error && <p className="rounded-md border border-destructive/30 bg-destructive/10 px-3 py-2 text-sm text-destructive">{error}</p>}

        <div className="overflow-x-auto rounded-lg border">
          <table className="w-full min-w-[860px]">
            <thead>
              <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                <th className="px-4 py-3">时间</th>
                <th className="px-4 py-3">类型</th>
                {showActor && <th className="px-4 py-3">用户</th>}
                <th className="px-4 py-3">操作</th>
                <th className="px-4 py-3">目标</th>
                <th className="px-4 py-3">IP</th>
                <th className="px-4 py-3">结果</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr key={item.id} className="border-b transition-colors last:border-b-0 hover:bg-accent/50">
                  <td className="px-4 py-3 text-xs font-mono text-muted-foreground">{formatTime(item.createdAt)}</td>
                  <td className="px-4 py-3">
                    <Badge variant={item.eventType === "LOGIN" ? "secondary" : "outline"} className="text-[10px]">
                      {item.eventType === "LOGIN" ? "登录" : "操作"}
                    </Badge>
                  </td>
                  {showActor && <td className="px-4 py-3 text-sm">{item.actorName}</td>}
                  <td className="px-4 py-3 text-sm">{item.action}</td>
                  <td className="max-w-[300px] truncate px-4 py-3 text-sm text-muted-foreground" title={item.target ?? item.path ?? ""}>
                    {item.target ?? item.path ?? "-"}
                  </td>
                  <td className="px-4 py-3 text-xs font-mono text-muted-foreground">{item.ipAddress ?? "-"}</td>
                  <td className="px-4 py-3">
                    <Badge variant={item.success ? "default" : "destructive"} className="text-[10px]">
                      {item.success ? "成功" : "失败"}
                    </Badge>
                  </td>
                </tr>
              ))}
              {!loading && items.length === 0 && (
                <tr>
                  <td colSpan={showActor ? 7 : 6} className="px-4 py-10 text-center text-sm text-muted-foreground">
                    暂无审计日志
                  </td>
                </tr>
              )}
              {loading && (
                <tr>
                  <td colSpan={showActor ? 7 : 6} className="px-4 py-10 text-center text-sm text-muted-foreground">
                    正在加载审计日志...
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>

        <div className="flex items-center justify-between text-sm text-muted-foreground">
          <span>共 {total} 条</span>
          <div className="flex items-center gap-2">
            <Button type="button" variant="outline" size="sm" disabled={page <= 1} onClick={() => setPage((current) => Math.max(current - 1, 1))}>
              上一页
            </Button>
            <span>{page} / {totalPages}</span>
            <Button type="button" variant="outline" size="sm" disabled={page >= totalPages} onClick={() => setPage((current) => current + 1)}>
              下一页
            </Button>
          </div>
        </div>
      </CardContent>
    </Card>
  );
}

function formatTime(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return new Intl.DateTimeFormat("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  }).format(date);
}
