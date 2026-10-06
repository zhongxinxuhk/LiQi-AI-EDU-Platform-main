"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Package, Plus, Search, RefreshCw, Trash2, Download, Eye } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

/**
 * 镜像管理列表（真实数据）。
 *
 * <p>对应方案文档 §4.1 A 类「管理·镜像管理」：后端
 * {@code GET /api/admin/lab/lab-images} 已就绪，本页只做接线。
 *
 * <p>与原写死版本的差异（接线即纠错）：原 mock 的 {@code size}（体积）、
 * {@code lastUsed}（最后使用时间）、{@code usageCount}（使用次数）后端均无对应
 * 字段——它们依赖镜像仓库与容器平台的真实探测（C 类，见第 7 期），
 * 因此不予编造，改为展示真实存在的 <b>框架 / Docker 引用 / 状态</b>。
 */
type LabImage = {
  id: string;
  name: string;
  tag: string | null;
  framework: string | null;
  dockerRef: string | null;
  description: string | null;
  status: string;
  createdBy: string | null;
  createdAt: string;
  updatedAt: string;
};

const STATUS_META: Record<string, { labelKey: string; variant: "default" | "secondary" | "outline" }> = {
  DRAFT: { labelKey: "statusDraft", variant: "secondary" },
  PUBLISHED: { labelKey: "statusPublished", variant: "default" },
  DEPRECATED: { labelKey: "statusDeprecated", variant: "outline" },
};

function statusMeta(status: string) {
  return STATUS_META[status] ?? { labelKey: "", variant: "outline" as const };
}

function imageRef(image: LabImage) {
  return image.tag ? `${image.name}:${image.tag}` : image.name;
}

export function LabImagesContent() {
  const t = getTranslations("Admin.labImages");
  const [images, setImages] = useState<LabImage[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [query, setQuery] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/admin/lab/lab-images", {
        cache: "no-store",
        credentials: "include",
      });
      const body: LabImage[] | { message?: string } = await response.json();
      if (!response.ok) {
        throw new Error((body as { message?: string }).message ?? t("loadFailed"));
      }
      setImages(Array.isArray(body) ? body : []);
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

  const filtered = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    if (!keyword) return images;
    return images.filter((image) =>
      imageRef(image).toLowerCase().includes(keyword),
    );
  }, [images, query]);

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">
            {t("subtitle")}{images.length > 0 ? t("subtitleCount", { count: images.length }) : ""}
          </p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" className="gap-2" disabled title={t("pullDisabledHint")}>
            <RefreshCw className="size-4" /> {t("pull")}
          </Button>
          <Button className="gap-2" disabled title={t("buildDisabledHint")}>
            <Plus className="size-4" /> {t("buildImage")}
          </Button>
        </div>
      </div>

      <div className="relative max-w-sm">
        <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
        <Input
          placeholder={t("searchPlaceholder")}
          className="h-9 pl-9"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
        />
      </div>

      {error && (
        <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
          {error}
        </p>
      )}

      <div className="space-y-3">
        {loading ? (
          <p className="py-10 text-center text-sm text-muted-foreground">{t("loading")}</p>
        ) : filtered.length === 0 ? (
          <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
            <Package className="mb-3 size-10 opacity-40" />
            <p className="text-sm">
              {images.length === 0 ? t("emptyAll") : t("emptyFiltered")}
            </p>
          </div>
        ) : (
          filtered.map((img) => {
            const meta = statusMeta(img.status);
            return (
              <Card key={img.id} className="transition-shadow hover:shadow-md">
                <CardContent className="flex items-center gap-4 p-4">
                  <div className="flex size-12 items-center justify-center rounded-xl bg-indigo-100 dark:bg-indigo-950">
                    <Package className="size-6 text-indigo-600" />
                  </div>
                  <div className="flex-1">
                    <div className="flex items-center gap-2">
                      <span className="font-mono text-sm font-semibold">{imageRef(img)}</span>
                      <Badge variant={meta.variant} className="text-[10px]">{meta.labelKey ? t(meta.labelKey) : img.status}</Badge>
                    </div>
                    <div className="mt-0.5 flex flex-wrap items-center gap-3 text-xs text-muted-foreground">
                      <span>{t("frameworkLabel")} {img.framework ?? t("frameworkUnset")}</span>
                      {img.dockerRef && <span className="font-mono">{t("dockerRefLabel")} {img.dockerRef}</span>}
                      {img.description && <span>{img.description}</span>}
                    </div>
                  </div>
                  <div className="flex gap-1">
                    <Button variant="ghost" size="icon" className="size-8" disabled title={t("detailDisabledHint")}>
                      <Eye className="size-4" />
                    </Button>
                    <Button variant="ghost" size="icon" className="size-8" disabled title={t("exportDisabledHint")}>
                      <Download className="size-4" />
                    </Button>
                    <Button variant="ghost" size="icon" className="size-8 text-destructive" disabled title={t("deleteDisabledHint")}>
                      <Trash2 className="size-4" />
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
