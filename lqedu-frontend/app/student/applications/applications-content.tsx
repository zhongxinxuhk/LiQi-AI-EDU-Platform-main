"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { AlertCircle, Calendar, FileText, Loader2, Plus, Tag } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { NotIntegratedNote } from "@/components/student/preference-feedback";
import { cn } from "@/lib/utils";
import { ApplicationCreateForm } from "@/components/student/application-create-form";
import { ApplicationDetailView } from "@/components/student/application-detail";
import { applicationJson, readApplicationDetail, type ApplicationDetail } from "@/lib/applications";

/*
 * 我的申请（真实数据）。
 *
 * 数据来自 GET /api/student/applications（BFF 用会话身份填充 studentId）：后端返回
 * 学生本人的申请并按「审批中优先 → 创建时间倒序」排序。可创建并查看审批结果，
 * 资源自动执行等剩余缺口由后端 notIntegrated 如实声明。
 */

/* ── 类型定义 ── */
type ApplicationStatus = "pending" | "approved" | "rejected";

/** 后端状态（枚举名）→ 页面状态；未知值不进入渲染（契约校验降级掉该行）。 */
const SERVER_STATUS: Record<string, ApplicationStatus> = {
  PENDING: "pending",
  APPROVED: "approved",
  REJECTED: "rejected",
};

/** 后端类别（6 类枚举）→ 文案键；未知值不进入渲染（契约校验降级掉该行）。 */
const CATEGORY_LABEL: Record<string, string> = {
  COMPUTE_RESOURCE: "category.computeResource",
  ENVIRONMENT: "category.environment",
  COMPETITION: "category.competition",
  AI_TOOL: "category.aiTool",
  RESOURCE: "category.resource",
  SECURITY: "category.security",
};

interface Application {
  id: string;
  title: string;
  category: string;
  status: ApplicationStatus;
  createdAt: string | null;
}

type ApplicationsPayload = {
  applications?: unknown;
  notIntegrated?: unknown;
  message?: unknown;
};

/**
 * 渲染侧契约边界：渲染期会被解引用的字段必须全部校验
 * （缺 id / 标题，或状态 / 类别无法归类 → 丢弃该行，不崩整页）。
 */
function readApplications(value: unknown): Application[] {
  if (!Array.isArray(value)) {
    return [];
  }
  const applications: Application[] = [];
  for (const item of value) {
    if (!item || typeof item !== "object") continue;
    const source = item as Record<string, unknown>;
    const status =
      typeof source.status === "string" ? SERVER_STATUS[source.status] : undefined;
    if (!status) continue;
    if (typeof source.id !== "string" || typeof source.title !== "string") continue;
    if (typeof source.category !== "string" || !CATEGORY_LABEL[source.category]) continue;
    applications.push({
      id: source.id,
      title: source.title,
      category: source.category,
      status,
      createdAt: typeof source.createdAt === "string" ? source.createdAt : null,
    });
  }
  return applications;
}

/** ISO 时间 → 「YYYY-MM-DD」（本地时区；数据取回后客户端渲染，无水合差异）。 */
function formatDate(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

type FilterKey = ApplicationStatus | "all";

/* ── 筛选配置（纯展示配置，不含申请数据；与原版 4 键一致） ── */
const FILTERS: { key: string; value: FilterKey }[] = [
  { key: "filter.all", value: "all" },
  { key: "filter.pending", value: "pending" },
  { key: "filter.approved", value: "approved" },
  { key: "filter.rejected", value: "rejected" },
];

const STATUS_LABEL: Record<ApplicationStatus, string> = {
  pending: "status.pending",
  approved: "status.approved",
  rejected: "status.rejected",
};

/* ── 状态徽章与指示条（版式与原版一致：黄 / 绿 / 红三色） ── */
const STATUS_CONFIG: Record<
  ApplicationStatus,
  { variant: "default" | "secondary" | "destructive"; dotClass: string }
> = {
  approved: { variant: "default", dotClass: "bg-green-500" },
  pending: { variant: "secondary", dotClass: "bg-yellow-500" },
  rejected: { variant: "destructive", dotClass: "bg-red-500" },
};

/* ── 主组件 ── */
const t = getTranslations("Student.applications");

export function ApplicationsContent() {
  const [applications, setApplications] = useState<Application[]>([]);
  const [notIntegrated, setNotIntegrated] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [activeFilter, setActiveFilter] = useState<FilterKey>("all");
  const [creating, setCreating] = useState(false);
  const [detail, setDetail] = useState<ApplicationDetail | null>(null);
  const [detailError, setDetailError] = useState<string | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [created, setCreated] = useState(false);

  async function openDetail(id: string) {
    setDetail(null); setDetailError(null); setDetailLoading(true);
    try {
      setDetail(readApplicationDetail(await applicationJson(await fetch(`/api/student/applications/${id}`, { cache: "no-store" }))));
    } catch (caught) { setDetailError(caught instanceof Error ? caught.message : t("loadFailed")); }
    finally { setDetailLoading(false); }
  }

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const response = await fetch("/api/student/applications", { cache: "no-store" });
      const payload = (await response.json().catch(() => null)) as ApplicationsPayload | null;
      if (!response.ok) {
        throw new Error(
          typeof payload?.message === "string" ? payload.message : t("loadFailed"),
        );
      }
      setApplications(readApplications(payload?.applications));
      setNotIntegrated(
        Array.isArray(payload?.notIntegrated)
          ? payload.notIntegrated.filter(
              (item): item is string => typeof item === "string",
            )
          : [],
      );
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    // 延迟到下一轮事件循环，避免在 effect 内同步 setState 触发级联渲染
    // （与考试 / 竞赛页面保持一致的写法）。
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  /* 筛选逻辑（列表已全量取回，本地过滤即真实过滤） */
  const filtered = useMemo(() => {
    return applications.filter(
      (item) => activeFilter === "all" || item.status === activeFilter,
    );
  }, [applications, activeFilter]);

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      {/* ── 页面标题 ── */}
      <div className="flex items-center justify-between">
        <h1 className="flex items-center gap-2 text-2xl font-bold">
          <FileText className="size-6 text-primary" />
          {t("title")}
        </h1>
        <Button size="sm" disabled={creating} onClick={() => { setCreating(true); setCreated(false); }}>
          <Plus className="size-4" />
          {t("newApplication")}
        </Button>
      </div>

      {creating && <ApplicationCreateForm onCancel={() => setCreating(false)} onCreated={() => {
        setCreating(false); setCreated(true); setActiveFilter("all"); void load();
      }} />}
      {created && <p role="status" className="text-sm text-primary">{t("created")}</p>}
      {detailLoading && <p role="status">{t("loading")}</p>}
      {detailError && <p role="alert" className="text-destructive">{detailError}</p>}
      {detail && <Card><CardContent className="space-y-4 py-5">
        <div className="flex items-center justify-between gap-4"><h2 className="font-medium break-words">{detail.title} · {t(STATUS_LABEL[SERVER_STATUS[detail.status]])}</h2><Button variant="outline" onClick={() => setDetail(null)}>{t("close")}</Button></div>
        <ApplicationDetailView item={detail} />
      </CardContent></Card>}

      {/* ── 筛选标签 ── */}
      <div className="flex gap-2">
        {FILTERS.map((f) => (
          <Button
            key={f.value}
            variant={activeFilter === f.value ? "default" : "outline"}
            size="sm"
            onClick={() => setActiveFilter(f.value)}
          >
            {t(f.key)}
          </Button>
        ))}
      </div>

      {/* ── 申请列表（加载 / 错误不伪装空态 / 空态 / 真实列表） ── */}
      {loading ? (
        <Card>
          <CardContent className="flex items-center justify-center gap-2 py-16 text-sm text-muted-foreground">
            <Loader2 className="size-4 animate-spin" />
            {t("loading")}
          </CardContent>
        </Card>
      ) : error !== null ? (
        <Card>
          <CardContent className="flex flex-col items-center gap-3 py-12">
            <div className="flex items-center gap-2 text-sm text-destructive">
              <AlertCircle className="size-4" />
              {error}
            </div>
            <Button variant="outline" size="sm" onClick={() => void load()}>
              {t("retry")}
            </Button>
          </CardContent>
        </Card>
      ) : filtered.length === 0 ? (
        <Card>
          <CardContent className="flex flex-col items-center justify-center py-16 text-muted-foreground">
            <FileText className="mb-3 size-10 opacity-40" />
            <p className="text-sm">{t("empty")}</p>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-3">
          {filtered.map((app) => {
            const statusConf = STATUS_CONFIG[app.status];

            return (
              <Card key={app.id} className="transition-shadow hover:shadow-md">
                <CardContent className="flex items-center gap-4 py-5">
                  {/* 状态指示条 */}
                  <div
                    className={cn(
                      "h-10 w-1 shrink-0 rounded-full",
                      statusConf.dotClass
                    )}
                  />

                  {/* 主体内容 */}
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="truncate text-sm font-medium">
                        {app.title}
                      </h3>
                      <Badge
                        variant={statusConf.variant}
                        className="shrink-0 text-[11px]"
                      >
                        {t(STATUS_LABEL[app.status])}
                      </Badge>
                    </div>

                    <div className="mt-1.5 flex items-center gap-4 text-xs text-muted-foreground">
                      <span className="flex items-center gap-1">
                        <Calendar className="size-3" />
                        {app.createdAt !== null ? formatDate(app.createdAt) : "—"}
                      </span>
                      <span className="flex items-center gap-1">
                        <Tag className="size-3" />
                        {t(CATEGORY_LABEL[app.category])}
                      </span>
                    </div>
                  </div>
                  <Button size="sm" variant="outline" disabled={detailLoading} onClick={() => void openDetail(app.id)}>{t("viewDetail")}</Button>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("notIntegrated")}
        title={t("notIntegratedTitle")}
      />
    </div>
  );
}
