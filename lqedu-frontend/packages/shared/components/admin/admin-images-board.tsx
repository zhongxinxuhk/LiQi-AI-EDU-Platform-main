"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Package, RefreshCw, Search } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface ImageEntry {
  name: string;
  providers: string[];
  templatesCount: number;
  courses: string[];
}

export function AdminImagesBoard() {
  const [images, setImages] = useState<ImageEntry[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [computeRes, tplRes] = await Promise.all([
        fetch("/api/admin/compute/overview", { cache: "no-store" }),
        fetch("/api/labs/templates", { cache: "no-store" }),
      ]);
      const map = new Map<string, { providers: Set<string>; templatesCount: number; courses: Set<string> }>();
      const ensure = (name: string) => {
        let entry = map.get(name);
        if (!entry) {
          entry = { providers: new Set(), templatesCount: 0, courses: new Set() };
          map.set(name, entry);
        }
        return entry;
      };

      if (computeRes.ok) {
        const cJson = await computeRes.json();
        for (const p of cJson.providers ?? []) {
          for (const img of p.images ?? []) {
            const name = typeof img === "string" ? img : img?.id || img?.name || img?.tag;
            if (name) ensure(String(name)).providers.add(String(p.type));
          }
        }
      }
      if (tplRes.ok) {
        const tpls = await tplRes.json();
        if (Array.isArray(tpls)) {
          for (const t of tpls) {
            if (t.imageId) {
              const e = ensure(String(t.imageId));
              e.templatesCount += 1;
              if (t.courseCode) e.courses.add(String(t.courseCode));
            }
          }
        }
      }

      setImages(
        Array.from(map.entries()).map(([name, info]) => ({
          name,
          providers: Array.from(info.providers),
          templatesCount: info.templatesCount,
          courses: Array.from(info.courses),
        }))
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载镜像目录失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => {
      void load();
    }, 0);
    return () => clearTimeout(timer);
  }, [load]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return images.filter((i) => !q || i.name.toLowerCase().includes(q) || i.courses.some((c) => c.toLowerCase().includes(q)));
  }, [images, search]);

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">实验镜像目录</h1>
          <p className="text-sm text-muted-foreground">实时汇总 Provisioner 异构供给器可用镜像与实验模板引用情况</p>
        </div>
        <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
          <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
          同步镜像列表
        </Button>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      <div className="relative max-w-sm">
        <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
        <Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="搜索镜像名称或课程编码…" className="h-9 pl-9" />
      </div>

      {loading ? (
        <Card><CardContent className="p-8 text-center text-sm text-muted-foreground">正在同步镜像目录…</CardContent></Card>
      ) : filtered.length === 0 ? (
        <Card><CardContent className="p-8 text-center text-sm text-muted-foreground">暂无镜像记录（启动 lqedu-provisioner 与 lqedu-lab 后自动汇总）。</CardContent></Card>
      ) : (
        <div className="space-y-3">
          {filtered.map((img) => (
            <Card key={img.name} className="transition-shadow hover:shadow-md">
              <CardContent className="flex flex-wrap items-center gap-4 p-4">
                <div className="flex size-11 shrink-0 items-center justify-center rounded-xl bg-indigo-100 dark:bg-indigo-950">
                  <Package className="size-5 text-indigo-600" />
                </div>
                <div className="min-w-[200px] flex-1">
                  <span className="font-mono text-sm font-semibold">{img.name}</span>
                  <div className="mt-1 flex flex-wrap items-center gap-1.5">
                    {img.providers.map((p) => (
                      <Badge key={p} variant="secondary" className="text-[10px]">{p}</Badge>
                    ))}
                    {img.courses.map((c) => (
                      <Badge key={c} variant="outline" className="text-[10px]">{c}</Badge>
                    ))}
                  </div>
                </div>
                <div className="text-center">
                  <p className="text-lg font-bold">{img.templatesCount}</p>
                  <p className="text-xs text-muted-foreground">关联实验模板</p>
                </div>
              </CardContent>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
}
