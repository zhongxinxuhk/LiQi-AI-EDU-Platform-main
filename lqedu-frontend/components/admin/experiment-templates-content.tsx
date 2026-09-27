"use client";

import { useCallback, useEffect, useState } from "react";
import { FlaskConical, Plus, Eye, Edit, Copy } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

/**
 * 实验模板列表（真实数据）。
 *
 * <p>对应方案文档 §4.1 A 类「管理·实验模板」：后端
 * {@code GET /api/admin/lab/experiment-templates} 已就绪，本页只做接线。
 *
 * <p>与原写死版本的差异（接线即纠错）：
 * <ul>
 *   <li>原 mock 有 {@code usageCount}「已使用次数」，后端并无该字段，
 *       不予编造，改为展示真实存在的<b>资源配置</b>（CPU / 内存 / GPU）；</li>
 *   <li>原 mock 的 {@code env} 改为真实的 {@code imageName}（运行镜像）。</li>
 * </ul>
 *
 * <p>写入类操作（新建 / 编辑 / 复制）不在第 1 期范围，按钮保留但显式禁用，
 * 不做「点了没反应」的假入口。
 */
type ExperimentTemplate = {
  id: string;
  courseId: string | null;
  chapterId: string | null;
  title: string;
  type: string | null;
  imageId: string | null;
  imageName: string | null;
  datasetId: string | null;
  datasetName: string | null;
  cpuMilli: number;
  memoryMb: number;
  gpu: number;
  instructions: string | null;
  status: string;
  createdBy: string | null;
  createdAt: string;
  updatedAt: string;
};

type TemplatePage = {
  items: ExperimentTemplate[];
  total: number;
  page: number;
  pageSize: number;
};

const STATUS_META: Record<string, { label: string; variant: "default" | "secondary" | "outline" }> = {
  DRAFT: { label: "草稿", variant: "secondary" },
  PUBLISHED: { label: "已发布", variant: "default" },
  ARCHIVED: { label: "已归档", variant: "outline" },
};

function statusMeta(status: string) {
  return STATUS_META[status] ?? { label: status, variant: "outline" as const };
}

/** cpuMilli（千分之一核）→ 可读核数，如 2000 → "2 核"、1500 → "1.5 核"。 */
function formatCpu(cpuMilli: number) {
  const cores = cpuMilli / 1000;
  return `${Number.isInteger(cores) ? cores : cores.toFixed(1)} 核`;
}

function formatMemory(memoryMb: number) {
  return memoryMb >= 1024
    ? `${Number.isInteger(memoryMb / 1024) ? memoryMb / 1024 : (memoryMb / 1024).toFixed(1)} GB`
    : `${memoryMb} MB`;
}

export function ExperimentTemplatesContent() {
  const [templates, setTemplates] = useState<ExperimentTemplate[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/admin/lab/experiment-templates", {
        cache: "no-store",
        credentials: "include",
      });
      const body: TemplatePage | { message?: string } = await response.json();
      if (!response.ok) {
        throw new Error((body as { message?: string }).message ?? "获取实验模板失败。");
      }
      const page = body as TemplatePage;
      setTemplates(Array.isArray(page.items) ? page.items : []);
      setTotal(typeof page.total === "number" ? page.total : 0);
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取实验模板失败。");
    } finally {
      setLoading(false);
    }
  }, []);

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
          <h1 className="text-2xl font-bold">实验模板</h1>
          <p className="text-sm text-muted-foreground">
            管理实验环境模板，快速创建实验任务{total > 0 ? `（共 ${total} 个）` : ""}
          </p>
        </div>
        <Button className="gap-2" disabled title="新建实验模板将在后续期次接入">
          <Plus className="size-4" /> 新建模板
        </Button>
      </div>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      <div className="space-y-3">
        {loading ? (
          <p className="py-10 text-center text-sm text-muted-foreground">加载中...</p>
        ) : templates.length === 0 ? (
          <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
            <FlaskConical className="mb-3 size-10 opacity-40" />
            <p className="text-sm">暂无实验模板，请在「实验管理」中创建。</p>
          </div>
        ) : (
          templates.map((tpl) => {
            const meta = statusMeta(tpl.status);
            return (
              <Card key={tpl.id} className="transition-shadow hover:shadow-md">
                <CardContent className="flex items-center gap-4 p-4">
                  <div className="flex size-12 items-center justify-center rounded-xl bg-teal-100 dark:bg-teal-950">
                    <FlaskConical className="size-6 text-teal-600" />
                  </div>
                  <div className="flex-1">
                    <h3 className="text-sm font-semibold">{tpl.title}</h3>
                    <div className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                      <Badge variant={meta.variant} className="text-[10px]">{meta.label}</Badge>
                      {tpl.type && <Badge variant="outline" className="text-[10px]">{tpl.type}</Badge>}
                      <span>镜像: {tpl.imageName ?? "未指定"}</span>
                      <span>
                        资源: {formatCpu(tpl.cpuMilli)} / {formatMemory(tpl.memoryMb)} / GPU {tpl.gpu}
                      </span>
                    </div>
                  </div>
                  <div className="flex gap-1">
                    <Button variant="ghost" size="icon" className="size-8" disabled title="详情将在后续期次接入">
                      <Eye className="size-4" />
                    </Button>
                    <Button variant="ghost" size="icon" className="size-8" disabled title="编辑将在后续期次接入">
                      <Edit className="size-4" />
                    </Button>
                    <Button variant="ghost" size="icon" className="size-8" disabled title="复制将在后续期次接入">
                      <Copy className="size-4" />
                    </Button>
                  </div>
                </CardContent>
              </Card>
            );
          })
        )}
      </div>
    </div>
  );
}
