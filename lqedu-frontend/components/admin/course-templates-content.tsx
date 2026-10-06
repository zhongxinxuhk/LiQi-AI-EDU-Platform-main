"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { FileText, Plus, Eye, Edit, Copy } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

/**
 * 课程模板列表（真实数据，第 5 期）。
 *
 * <p>对应方案文档 §5.1.2 管理端「课程模板」行：新增 {@code edu_course_template}
 * 表与 {@code GET /api/admin/course-templates}（列表）。章节数 / 实验数由
 * {@code chapters} JSONB 实时计算，不冗余存储。本批次只建表不灌数据；写入类
 * 能力（新建 / 详情 / 编辑 / 复制 / 从模板实例化课程）尚未接入，按钮保留原版
 * 位置但显式置灰，并在 title 说明归属期次，不做「点了没反应」的假入口。
 *
 * <p><b>版式与原版逐块保持一致</b>：同样的标题栏与「新建模板」按钮、同样的
 * 卡片栅格（图标 + 状态徽标 + 名称 + 章 / 实验 / 使用次数行 + 三个图标操作钮）。
 * 原版写死的 4 条模板全部删除，改为渲染真实列表。空表呈现为空态；请求失败
 * 只呈现错误横幅，不落空态（空态仅代表「后端连通且确实没有模板」）。
 */
type CourseTemplate = {
  id: string;
  name: string;
  description: string | null;
  status: string;
  chapterCount: number;
  experimentCount: number;
  usageCount: number;
  createdAt: string;
  updatedAt: string;
};

type TemplatePage = {
  items: CourseTemplate[];
  total: number;
  page: number;
  pageSize: number;
};

/** 状态 → 展示元数据（静态字面量）；未知状态降级显示原始值，不虚构标签。 */
const STATUS_META: Record<string, { labelKey: string; variant: "default" | "secondary" | "outline" }> = {
  ACTIVE: { labelKey: "statusActive", variant: "default" },
  DRAFT: { labelKey: "statusDraft", variant: "secondary" },
};

function statusMeta(status: string) {
  return STATUS_META[status] ?? { labelKey: "", variant: "outline" as const };
}

export function CourseTemplatesContent() {
  const t = getTranslations("Admin.courseTemplates");
  const [templates, setTemplates] = useState<CourseTemplate[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/admin/course-templates", {
        cache: "no-store",
        credentials: "include",
      });
      const body: TemplatePage | { message?: string } = await response.json();
      if (!response.ok) {
        throw new Error((body as { message?: string }).message ?? t("loadFailed"));
      }
      const page = body as TemplatePage;
      setTemplates(Array.isArray(page.items) ? page.items : []);
      setTotal(typeof page.total === "number" ? page.total : 0);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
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

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">
            {t("subtitle")}{total > 0 ? t("subtitleCount", { count: total }) : ""}
          </p>
        </div>
        <Button className="gap-2" disabled title={t("createDisabledHint")}>
          <Plus className="size-4" /> {t("createTemplate")}
        </Button>
      </div>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      {loading ? (
        <p className="py-10 text-center text-sm text-muted-foreground">{t("loading")}</p>
      ) : error ? null : templates.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <FileText className="mb-3 size-10 opacity-40" />
          <p className="text-sm">{t("empty")}</p>
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {templates.map((tpl) => {
            const meta = statusMeta(tpl.status);
            return (
              <Card key={tpl.id} className="transition-shadow hover:shadow-md">
                <CardContent className="p-5">
                  <div className="flex items-start justify-between">
                    <div className="flex size-10 items-center justify-center rounded-xl bg-amber-100 dark:bg-amber-950">
                      <FileText className="size-5 text-amber-600" />
                    </div>
                    <Badge variant={meta.variant} className="text-[10px]">
                      {meta.labelKey ? t(meta.labelKey) : tpl.status}
                    </Badge>
                  </div>
                  <h3 className="mt-3 text-sm font-semibold line-clamp-2">{tpl.name}</h3>
                  <div className="mt-2 flex items-center gap-3 text-xs text-muted-foreground">
                    <span>{t("chaptersUnit", { count: tpl.chapterCount })}</span>
                    <span>{t("experimentsUnit", { count: tpl.experimentCount })}</span>
                    <span>{t("usageCount", { count: tpl.usageCount })}</span>
                  </div>
                  <div className="mt-3 flex justify-end gap-1 border-t pt-3">
                    <Button variant="ghost" size="icon" className="size-7" disabled title={t("detailDisabledHint")}>
                      <Eye className="size-3.5" />
                    </Button>
                    <Button variant="ghost" size="icon" className="size-7" disabled title={t("editDisabledHint")}>
                      <Edit className="size-3.5" />
                    </Button>
                    <Button variant="ghost" size="icon" className="size-7" disabled title={t("copyDisabledHint")}>
                      <Copy className="size-3.5" />
                    </Button>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
