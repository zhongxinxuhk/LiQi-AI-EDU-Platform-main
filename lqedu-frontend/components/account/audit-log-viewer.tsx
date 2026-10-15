"use client";
import { SelectField } from "@/components/ui/form-controls";

import { useEffect, useMemo, useState } from "react";
import { Search, ShieldCheck } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import type { AuditEventType, AuditLogItem, AuditLogPage } from "@/lib/audit-log";
import { getTranslations } from "@/lib/static-translations";

type AuditLogViewerProps = {
  endpoint: string;
  title?: string;
  description?: string;
  showActor?: boolean;
};

export function AuditLogViewer({
  endpoint,
  title,
  description,
  showActor = false,
}: AuditLogViewerProps) {
  const t = getTranslations("Account.auditLog");
  const resolvedTitle = title ?? t("title");
  const resolvedDescription = description ?? t("description");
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
        const body = await response.json().catch(() => ({ message: t("loadFailed") }));
        if (!response.ok) {
          throw new Error(body.message ?? t("loadFailed"));
        }
        // 契约校验：items 非数组会在表格渲染期直接崩页；total 非数字会让分页出现 NaN
        const pageBody = (body ?? {}) as Partial<AuditLogPage>;
        if (!Array.isArray(pageBody.items) || typeof pageBody.total !== "number") {
          throw new Error(t("dataInvalid"));
        }
        setItems(pageBody.items);
        setTotal(pageBody.total);
      } catch (err) {
        if ((err as Error).name !== "AbortError") {
          setError(err instanceof Error ? err.message : t("loadFailed"));
        }
      } finally {
        setLoading(false);
      }
    }
    void loadLogs();
    return () => controller.abort();
  }, [endpoint, params, t]);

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
              {resolvedTitle}
            </CardTitle>
            <p className="mt-1 text-sm text-muted-foreground">{resolvedDescription}</p>
          </div>
          <SelectField
            value={type}
            onChange={(event) => changeType(event.target.value as AuditEventType | "")}
            className="h-9 rounded-md border bg-background px-3 text-sm"
          >
            <option value="">{t("allTypes")}</option>
            <option value="LOGIN">{t("typeLogin")}</option>
            <option value="OPERATION">{t("typeOperation")}</option>
          </SelectField>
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
              placeholder={t("searchPlaceholder")}
              className="h-9 pl-9"
            />
          </div>
          <Button type="button" variant="outline" size="sm" onClick={applySearch}>{t("search")}</Button>
        </div>

        {error && <p className="rounded-md border border-destructive/30 bg-destructive/10 px-3 py-2 text-sm text-destructive">{error}</p>}

        <div className="overflow-x-auto rounded-lg border">
          <table className="w-full min-w-[860px]">
            <thead>
              <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                <th className="px-4 py-3">{t("colTime")}</th>
                <th className="px-4 py-3">{t("colType")}</th>
                {showActor && <th className="px-4 py-3">{t("colUser")}</th>}
                <th className="px-4 py-3">{t("colAction")}</th>
                <th className="px-4 py-3">{t("colTarget")}</th>
                <th className="px-4 py-3">{t("colIp")}</th>
                <th className="px-4 py-3">{t("colResult")}</th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr key={item.id} className="border-b transition-colors last:border-b-0 hover:bg-accent/50">
                  <td className="px-4 py-3 text-xs font-mono text-muted-foreground">{formatTime(item.createdAt)}</td>
                  <td className="px-4 py-3">
                    <Badge variant={item.eventType === "LOGIN" ? "secondary" : "outline"} className="text-[10px]">
                      {item.eventType === "LOGIN" ? t("eventLogin") : t("eventOperation")}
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
                      {item.success ? t("success") : t("failed")}
                    </Badge>
                  </td>
                </tr>
              ))}
              {!loading && items.length === 0 && (
                <tr>
                  <td colSpan={showActor ? 7 : 6} className="px-4 py-10 text-center text-sm text-muted-foreground">
                    {t("empty")}
                  </td>
                </tr>
              )}
              {loading && (
                <tr>
                  <td colSpan={showActor ? 7 : 6} className="px-4 py-10 text-center text-sm text-muted-foreground">
                    {t("loading")}
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>

        <div className="flex items-center justify-between text-sm text-muted-foreground">
          <span>{t("total", { total })}</span>
          <div className="flex items-center gap-2">
            <Button type="button" variant="outline" size="sm" disabled={page <= 1} onClick={() => setPage((current) => Math.max(current - 1, 1))}>
              {t("previous")}
            </Button>
            <span>{page} / {totalPages}</span>
            <Button type="button" variant="outline" size="sm" disabled={page >= totalPages} onClick={() => setPage((current) => current + 1)}>
              {t("next")}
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
