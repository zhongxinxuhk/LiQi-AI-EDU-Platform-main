"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import { Link } from "@/lib/navigation";
import {
  BookOpen,
  CheckCircle2,
  ChevronRight,
  Clock,
  Filter,
  FlaskConical,
  KeyRound,
  RefreshCw,
  Search,
  Users,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

interface StudentDashboardPayload {
  summary: {
    availableLabs: number;
    inProgressLabs: number;
    completedLabs: number;
    classCount: number;
    avgScore: number | null;
  };
  templates: Array<{
    id: string;
    code: string;
    title: string;
    courseCode: string | null;
    description: string | null;
    gpuCount: number;
  }>;
  submissions: Array<{
    id: string;
    templateId: string;
    status: string;
    score: number | null;
    maxScore: number;
  }>;
  classes: Array<{
    id: string;
    name: string;
    code?: string;
    studentCount?: number;
  }>;
}

const COLORS = [
  { bg: "bg-blue-100 dark:bg-blue-950", icon: "text-blue-600 dark:text-blue-400", accent: "bg-blue-600" },
  { bg: "bg-emerald-100 dark:bg-emerald-950", icon: "text-emerald-600 dark:text-emerald-400", accent: "bg-emerald-600" },
  { bg: "bg-purple-100 dark:bg-purple-950", icon: "text-purple-600 dark:text-purple-400", accent: "bg-purple-600" },
  { bg: "bg-orange-100 dark:bg-orange-950", icon: "text-orange-600 dark:text-orange-400", accent: "bg-orange-600" },
];

type FilterKey = "all" | "inProgress" | "completed";

export default function CoursesContent() {
  const t = useTranslations("Student");
  const [data, setData] = useState<StudentDashboardPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [activeFilter, setActiveFilter] = useState<FilterKey>("all");
  const [searchQuery, setSearchQuery] = useState("");
  const [joinCode, setJoinCode] = useState("");
  const [joining, setJoining] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch("/api/dashboard/student", { cache: "no-store" });
      const json = await res.json();
      if (!res.ok) throw new Error(json?.message || "加载课程目录失败");
      setData(json as StudentDashboardPayload);
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载课程目录失败");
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

  const handleJoinByCode = async () => {
    if (!joinCode.trim()) return;
    setJoining(true);
    setNotice(null);
    setError(null);
    try {
      const res = await fetch("/api/student/classes/join", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ joinCode: joinCode.trim() }),
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json?.message || "入班申请失败");
      setNotice("已提交入班申请，等待教师审批或自动加入生效。");
      setJoinCode("");
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "入班申请失败");
    } finally {
      setJoining(false);
    }
  };

  const courses = useMemo(() => {
    const tpls = data?.templates ?? [];
    const subs = data?.submissions ?? [];
    const grouped = new Map<
      string,
      { code: string; titles: string[]; totalLabs: number; completedLabs: number; startedLabs: number }
    >();
    for (const tpl of tpls) {
      const code = tpl.courseCode || "AI-LAB";
      const cur = grouped.get(code) ?? {
        code,
        titles: [],
        totalLabs: 0,
        completedLabs: 0,
        startedLabs: 0,
      };
      cur.totalLabs += 1;
      cur.titles.push(tpl.title);
      const sub = subs.find((s) => s.templateId === tpl.id);
      if (sub) {
        cur.startedLabs += 1;
        if (sub.status === "GRADED") cur.completedLabs += 1;
      }
      grouped.set(code, cur);
    }
    return Array.from(grouped.values()).map((g, idx) => ({
      id: g.code,
      title: g.code,
      subtitle: g.titles.slice(0, 2).join(" · "),
      experiments: g.totalLabs,
      completedLabs: g.completedLabs,
      progress: g.totalLabs > 0 ? Math.round((g.completedLabs / g.totalLabs) * 100) : 0,
      started: g.startedLabs > 0,
      colorScheme: COLORS[idx % COLORS.length],
    }));
  }, [data]);

  const filteredCourses = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return courses.filter((course) => {
      const matchesSearch =
        !q ||
        course.title.toLowerCase().includes(q) ||
        course.subtitle.toLowerCase().includes(q);
      if (!matchesSearch) return false;
      if (activeFilter === "all") return true;
      if (activeFilter === "completed") return course.progress === 100;
      if (activeFilter === "inProgress") return course.started && course.progress < 100;
      return true;
    });
  }, [courses, searchQuery, activeFilter]);

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">我的课程与教学班</h1>
          <p className="text-sm text-muted-foreground">实时同步所属教学班、实验课程列表与个人完成进度</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="flex items-center gap-1.5">
            <Input
              value={joinCode}
              onChange={(e) => setJoinCode(e.target.value)}
              placeholder="输入入班邀请码…"
              className="h-8 w-40 text-xs"
            />
            <Button size="sm" variant="secondary" className="h-8 gap-1 text-xs" disabled={joining} onClick={() => void handleJoinByCode()}>
              <KeyRound className="size-3.5" />
              加入班级
            </Button>
          </div>
          <Button variant="outline" size="sm" className="h-8 gap-1.5" onClick={() => void load()} disabled={loading}>
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新
          </Button>
        </div>
      </div>

      {notice && (
        <div className="flex items-center gap-2 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-2 text-sm text-emerald-700 dark:text-emerald-300">
          <CheckCircle2 className="size-4 shrink-0" />
          <span>{notice}</span>
        </div>
      )}
      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      {(data?.classes ?? []).length > 0 && (
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-xs font-medium text-muted-foreground">已关联教学班：</span>
          {(data?.classes ?? []).map((cls) => (
            <Badge key={cls.id} variant="secondary" className="gap-1 text-xs">
              <Users className="size-3" />
              {cls.name}
              {cls.studentCount != null ? ` (${cls.studentCount}人)` : ""}
            </Badge>
          ))}
        </div>
      )}

      <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            placeholder={t("courses.searchPlaceholder")}
            className="h-9 pl-9"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
        </div>
        <div className="flex gap-2">
          <Button variant={activeFilter === "all" ? "default" : "outline"} size="sm" onClick={() => setActiveFilter("all")}>
            <Filter className="size-3.5" />
            {t("courses.filter.all")}
          </Button>
          <Button variant={activeFilter === "inProgress" ? "default" : "outline"} size="sm" onClick={() => setActiveFilter("inProgress")}>
            <Clock className="size-3.5" />
            {t("courses.filter.inProgress")}
          </Button>
          <Button variant={activeFilter === "completed" ? "default" : "outline"} size="sm" onClick={() => setActiveFilter("completed")}>
            {t("courses.filter.completed")}
          </Button>
        </div>
      </div>

      {loading ? (
        <div className="rounded-xl border py-14 text-center text-sm text-muted-foreground">
          正在同步我的课程与实验进度…
        </div>
      ) : filteredCourses.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-14 text-muted-foreground">
          <BookOpen className="mb-3 size-10 opacity-40" />
          <p className="text-sm">暂无匹配的实验课程</p>
        </div>
      ) : (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {filteredCourses.map((course) => {
            const statusKey =
              course.progress === 100
                ? "completed"
                : course.started
                  ? "inProgress"
                  : "notStarted";

            return (
              <Card key={course.id} className="group overflow-hidden transition-shadow hover:shadow-lg">
                <div className={cn("flex h-24 items-center justify-center", course.colorScheme.bg)}>
                  <BookOpen className={cn("size-10 opacity-80", course.colorScheme.icon)} />
                </div>
                <CardContent className="space-y-3 p-5">
                  <div className="flex items-start justify-between gap-2">
                    <h3 className="font-mono text-sm font-semibold leading-snug">{course.title}</h3>
                    <Badge
                      variant={statusKey === "completed" ? "default" : statusKey === "inProgress" ? "secondary" : "outline"}
                      className="shrink-0 text-[10px]"
                    >
                      {t(`courses.status.${statusKey}`)}
                    </Badge>
                  </div>
                  <p className="line-clamp-2 text-xs text-muted-foreground">{course.subtitle}</p>
                  <div className="flex items-center gap-3 text-xs text-muted-foreground">
                    <span className="flex items-center gap-1">
                      <FlaskConical className="size-3" />
                      {course.completedLabs}/{course.experiments} 已完成实验
                    </span>
                  </div>
                  <div>
                    <div className="mb-1 flex items-center justify-between text-xs">
                      <span className="text-muted-foreground">{t("courses.progress")}</span>
                      <span className="font-medium">{course.progress}%</span>
                    </div>
                    <div className="h-2 w-full overflow-hidden rounded-full bg-muted">
                      <div
                        className={cn("h-full rounded-full transition-all", course.colorScheme.accent)}
                        style={{ width: `${course.progress}%` }}
                      />
                    </div>
                  </div>
                  <Link href="/student/lab" className="block">
                    <Button variant="outline" size="sm" className="mt-1 w-full justify-between">
                      进入实验列表
                      <ChevronRight className="size-4 transition-transform group-hover:translate-x-0.5" />
                    </Button>
                  </Link>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
