"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { BookOpen, FlaskConical, RefreshCw, Search, Users } from "lucide-react";
import { Link } from "@/lib/navigation";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface ClassRecord {
  id: string;
  name: string;
  code?: string;
  schoolName?: string;
  collegeName?: string;
  majorName?: string;
  status?: string;
  studentCount?: number;
  teacherCount?: number;
  updatedAt?: string;
}

interface TemplateItem {
  id: string;
  code: string;
  title: string;
  courseCode: string | null;
  enabled: boolean;
}

export function CourseCatalogBoard({
  title,
  subtitle,
  role,
}: {
  title: string;
  subtitle: string;
  role: "admin" | "teacher";
}) {
  const [classes, setClasses] = useState<ClassRecord[]>([]);
  const [templates, setTemplates] = useState<TemplateItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<"ALL" | "ACTIVE" | "ARCHIVED">("ALL");

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [clsRes, tplRes] = await Promise.all([
        fetch("/api/admin/academic/classes?page=1&pageSize=100", { cache: "no-store" }),
        fetch("/api/labs/templates", { cache: "no-store" }),
      ]);
      if (clsRes.ok) {
        const clsJson = await clsRes.json();
        const items = Array.isArray(clsJson) ? clsJson : clsJson.items ?? [];
        setClasses(items);
      }
      if (tplRes.ok) {
        const tplJson = await tplRes.json();
        setTemplates(Array.isArray(tplJson) ? tplJson : []);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载课程与教学班目录失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  // Group templates by courseCode so course cards also reflect real lab courses even before classes are created
  const courseGroups = useMemo(() => {
    const map = new Map<string, { courseCode: string; experimentCount: number; titles: string[] }>();
    for (const t of templates) {
      const code = t.courseCode || "GENERAL";
      const cur = map.get(code) ?? { courseCode: code, experimentCount: 0, titles: [] };
      cur.experimentCount += 1;
      cur.titles.push(t.title);
      map.set(code, cur);
    }
    return Array.from(map.values());
  }, [templates]);

  const filteredClasses = useMemo(() => {
    const q = search.trim().toLowerCase();
    return classes.filter((c) => {
      const st = (c.status || "ACTIVE").toUpperCase();
      if (statusFilter !== "ALL" && st !== statusFilter) return false;
      if (!q) return true;
      return (
        c.name.toLowerCase().includes(q) ||
        (c.code || "").toLowerCase().includes(q) ||
        (c.majorName || "").toLowerCase().includes(q)
      );
    });
  }, [classes, search, statusFilter]);

  return (
    <div className="mx-auto max-w-6xl space-y-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{title}</h1>
          <p className="text-sm text-muted-foreground">{subtitle}</p>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={() => void load()} disabled={loading} className="gap-1.5">
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新
          </Button>
          <Link href={role === "admin" ? "/admin/classes" : "/teacher/experiments"}>
            <Button size="sm">{role === "admin" ? "管理教学班" : "管理实验项目"}</Button>
          </Link>
        </div>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      {/* 按课程编码聚合的真实实验课程 */}
      {courseGroups.length > 0 && (
        <div className="space-y-2.5">
          <h2 className="text-sm font-semibold text-muted-foreground">已配置实验课程（来源：lqedu-lab）</h2>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {courseGroups.map((g) => (
              <Card key={g.courseCode} className="transition-shadow hover:shadow-md">
                <CardContent className="p-4">
                  <div className="flex items-center justify-between">
                    <div className="flex size-9 items-center justify-center rounded-lg bg-blue-100 dark:bg-blue-950">
                      <BookOpen className="size-4 text-blue-600" />
                    </div>
                    <Badge variant="default" className="text-[10px]">
                      {g.experimentCount} 个实验
                    </Badge>
                  </div>
                  <h3 className="mt-3 font-mono text-sm font-semibold">{g.courseCode}</h3>
                  <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">
                    {g.titles.join(" · ")}
                  </p>
                </CardContent>
              </Card>
            ))}
          </div>
        </div>
      )}

      {/* 教学班列表（来源：lqedu-academic） */}
      <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-semibold text-muted-foreground">教学班目录（来源：lqedu-academic）</h2>
          <div className="flex items-center gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="搜索班级名称或专业…"
                className="h-8 w-48 pl-8 text-xs"
              />
            </div>
            {(["ALL", "ACTIVE", "ARCHIVED"] as const).map((st) => (
              <Button
                key={st}
                size="sm"
                variant={statusFilter === st ? "default" : "outline"}
                className="h-8 text-xs"
                onClick={() => setStatusFilter(st)}
              >
                {st === "ALL" ? "全部" : st === "ACTIVE" ? "进行中" : "已归档"}
              </Button>
            ))}
          </div>
        </div>

        {loading ? (
          <Card><CardContent className="p-8 text-center text-sm text-muted-foreground">正在加载教学班与课程…</CardContent></Card>
        ) : filteredClasses.length === 0 ? (
          <Card><CardContent className="p-8 text-center text-sm text-muted-foreground">暂无教学班记录，可前往「班级管理」创建教学班。</CardContent></Card>
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {filteredClasses.map((cls) => (
              <Card key={cls.id} className="transition-shadow hover:shadow-md">
                <CardContent className="p-4">
                  <div className="flex items-start justify-between">
                    <div className="flex size-9 items-center justify-center rounded-lg bg-emerald-100 dark:bg-emerald-950">
                      <FlaskConical className="size-4 text-emerald-600" />
                    </div>
                    <Badge variant={cls.status === "ARCHIVED" ? "secondary" : "default"} className="text-[10px]">
                      {cls.status || "ACTIVE"}
                    </Badge>
                  </div>
                  <h3 className="mt-3 line-clamp-1 text-sm font-semibold">{cls.name}</h3>
                  <p className="mt-1 text-xs text-muted-foreground">
                    {[cls.schoolName, cls.collegeName, cls.majorName].filter(Boolean).join(" · ") || "默认院系"}
                  </p>
                  <div className="mt-3 flex items-center gap-4 border-t pt-2.5 text-xs text-muted-foreground">
                    <span className="inline-flex items-center gap-1">
                      <Users className="size-3.5" />
                      {cls.studentCount ?? 0} 名学生
                    </span>
                    <span>{cls.teacherCount ?? 0} 名教师</span>
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
