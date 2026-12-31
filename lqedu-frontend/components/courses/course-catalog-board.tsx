"use client";

import { useEffect, useMemo, useState } from "react";
import { BookOpen, Calendar, FlaskConical, Plus, RefreshCw, Search, Users, X } from "lucide-react";
import { Link } from "@/lib/navigation";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface ClassRecord {
  id: string;
  name: string;
  code?: string;
  majorName?: string;
  status?: string;
  studentCount?: number;
  teacherCount?: number;
}

interface AcademicCourseItem {
  id: string;
  code: string;
  title: string;
  semester: string;
  credits: number;
  hours: number;
  description?: string | null;
  status: string;
  chapterCount: number;
  classCount: number;
}

interface ScheduleItem {
  id: string;
  courseCode: string;
  courseTitle: string;
  className: string | null;
  weekday: number;
  slotIndex: number;
  startWeek: number;
  endWeek: number;
  room: string;
  semester: string;
}

interface TemplateItem {
  id: string;
  code: string;
  title: string;
  courseCode: string | null;
  enabled: boolean;
}

const WEEKDAYS = ["", "周一", "周二", "周三", "周四", "周五", "周六", "周日"];
const SLOTS = ["08:00-09:40", "10:00-11:40", "14:00-15:40", "16:00-17:40", "19:00-20:40"];

export function CourseCatalogBoard({
  title,
  subtitle,
  role,
}: {
  title: string;
  subtitle: string;
  role: "admin" | "teacher";
}) {
  const [courses, setCourses] = useState<AcademicCourseItem[]>([]);
  const [schedules, setSchedules] = useState<ScheduleItem[]>([]);
  const [classes, setClasses] = useState<ClassRecord[]>([]);
  const [templates, setTemplates] = useState<TemplateItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<"ALL" | "ACTIVE" | "ARCHIVED">("ALL");
  const [refreshTick, setRefreshTick] = useState(0);

  // Create course form
  const [showCreateCourse, setShowCreateCourse] = useState(false);
  const [courseCode, setCourseCode] = useState("");
  const [courseTitle, setCourseTitle] = useState("");
  const [courseSemester, setCourseSemester] = useState("2026-Autumn");
  const [courseCredits, setCourseCredits] = useState("3.0");
  const [courseHours, setCourseHours] = useState("48");
  const [courseClassId, setCourseClassId] = useState("");

  // Create schedule form
  const [showCreateSchedule, setShowCreateSchedule] = useState(false);
  const [schedCourseId, setSchedCourseId] = useState("");
  const [schedClassId, setSchedClassId] = useState("");
  const [schedWeekday, setSchedWeekday] = useState("1");
  const [schedSlotIndex, setSchedSlotIndex] = useState("0");
  const [schedRoom, setSchedRoom] = useState("AI-Lab-A301");
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const [courseRes, schedRes, clsRes, tplRes] = await Promise.all([
          fetch("/api/admin/academic/courses?page=1&pageSize=100", { cache: "no-store" }),
          fetch("/api/admin/academic/schedules", { cache: "no-store" }),
          fetch("/api/admin/academic/classes?page=1&pageSize=100", { cache: "no-store" }),
          fetch("/api/labs/templates", { cache: "no-store" }),
        ]);
        if (courseRes.ok && active) {
          const json = (await courseRes.json()) as { items?: AcademicCourseItem[] };
          setCourses(Array.isArray(json.items) ? json.items : []);
        }
        if (schedRes.ok && active) {
          const json = (await schedRes.json()) as ScheduleItem[];
          setSchedules(Array.isArray(json) ? json : []);
        }
        if (clsRes.ok && active) {
          const clsJson = (await clsRes.json()) as { items?: ClassRecord[] } | ClassRecord[];
          const items = Array.isArray(clsJson) ? clsJson : clsJson.items ?? [];
          setClasses(items);
        }
        if (tplRes.ok && active) {
          const tplJson = (await tplRes.json()) as TemplateItem[];
          setTemplates(Array.isArray(tplJson) ? tplJson : []);
        }
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载课程与教务数据失败");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const handleCreateCourse = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/admin/academic/courses", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          code: courseCode.trim(),
          title: courseTitle.trim(),
          semester: courseSemester.trim(),
          credits: Number(courseCredits) || 3.0,
          hours: Number(courseHours) || 48,
          classIds: courseClassId ? [courseClassId] : [],
        }),
      });
      const body = (await res.json().catch(() => ({}))) as { message?: string; code?: string };
      if (!res.ok) {
        setError(body.message || `创建课程失败 (${res.status})`);
        return;
      }
      setNotice(`已创建教务课程：${body.code || courseCode}`);
      setCourseCode("");
      setCourseTitle("");
      setShowCreateCourse(false);
      setRefreshTick((v) => v + 1);
    } finally {
      setSubmitting(false);
    }
  };

  const handleCreateSchedule = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!schedCourseId) {
      setError("请选择要排课的课程。");
      return;
    }
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/admin/academic/schedules", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          courseId: schedCourseId,
          classId: schedClassId || undefined,
          weekday: Number(schedWeekday),
          slotIndex: Number(schedSlotIndex),
          startWeek: 1,
          endWeek: 16,
          room: schedRoom.trim(),
        }),
      });
      const body = (await res.json().catch(() => ({}))) as { message?: string };
      if (!res.ok) {
        setError(body.message || `新增排课失败 (${res.status})`);
        return;
      }
      setNotice("排课已保存并自动完成班级冲突校验。");
      setShowCreateSchedule(false);
      setRefreshTick((v) => v + 1);
    } finally {
      setSubmitting(false);
    }
  };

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
        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => {
              setLoading(true);
              setRefreshTick((v) => v + 1);
            }}
            disabled={loading}
            className="gap-1.5"
          >
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新
          </Button>
          <Button
            variant="outline"
            size="sm"
            className="gap-1.5"
            onClick={() => setShowCreateSchedule((v) => !v)}
          >
            {showCreateSchedule ? <X className="size-3.5" /> : <Calendar className="size-3.5" />}
            新增排课
          </Button>
          <Button
            size="sm"
            className="gap-1.5"
            onClick={() => setShowCreateCourse((v) => !v)}
          >
            {showCreateCourse ? <X className="size-3.5" /> : <Plus className="size-3.5" />}
            新建课程
          </Button>
          <Link href={role === "admin" ? "/admin/classes" : "/teacher/experiments"}>
            <Button variant="secondary" size="sm">
              {role === "admin" ? "管理教学班" : "管理实验项目"}
            </Button>
          </Link>
        </div>
      </div>

      {notice && (
        <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-2 text-sm text-emerald-700 dark:text-emerald-300">
          {notice}
        </div>
      )}
      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-2 text-sm text-destructive">
          {error}
        </div>
      )}

      {showCreateCourse && (
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="text-base">新建教务课程（写入 lqedu-academic）</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleCreateCourse(e)} className="grid gap-3 sm:grid-cols-3">
              <Input value={courseCode} onChange={(e) => setCourseCode(e.target.value)} placeholder="课程号（如 AI-301）" required />
              <Input value={courseTitle} onChange={(e) => setCourseTitle(e.target.value)} placeholder="课程名称（如 深度学习工程）" required />
              <Input value={courseSemester} onChange={(e) => setCourseSemester(e.target.value)} placeholder="学期（如 2026-Autumn）" />
              <Input type="number" step="0.5" value={courseCredits} onChange={(e) => setCourseCredits(e.target.value)} placeholder="学分" />
              <Input type="number" value={courseHours} onChange={(e) => setCourseHours(e.target.value)} placeholder="学时" />
              <select
                value={courseClassId}
                onChange={(e) => setCourseClassId(e.target.value)}
                className="h-9 rounded-md border bg-background px-3 text-sm"
              >
                <option value="">关联教学班（可选）</option>
                {classes.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
              <Button type="submit" size="sm" disabled={submitting}>
                {submitting ? "保存中..." : "确认创建课程"}
              </Button>
            </form>
          </CardContent>
        </Card>
      )}

      {showCreateSchedule && (
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="text-base">新增排课记录（含班级时间冲突校验）</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleCreateSchedule(e)} className="grid gap-3 sm:grid-cols-3">
              <select
                value={schedCourseId}
                onChange={(e) => setSchedCourseId(e.target.value)}
                className="h-9 rounded-md border bg-background px-3 text-sm"
                required
              >
                <option value="">选择课程 *</option>
                {courses.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.code} · {c.title}
                  </option>
                ))}
              </select>
              <select
                value={schedClassId}
                onChange={(e) => setSchedClassId(e.target.value)}
                className="h-9 rounded-md border bg-background px-3 text-sm"
              >
                <option value="">选择班级（可选）</option>
                {classes.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
              <select
                value={schedWeekday}
                onChange={(e) => setSchedWeekday(e.target.value)}
                className="h-9 rounded-md border bg-background px-3 text-sm"
              >
                {[1, 2, 3, 4, 5, 6, 7].map((d) => (
                  <option key={d} value={d}>
                    {WEEKDAYS[d]}
                  </option>
                ))}
              </select>
              <select
                value={schedSlotIndex}
                onChange={(e) => setSchedSlotIndex(e.target.value)}
                className="h-9 rounded-md border bg-background px-3 text-sm"
              >
                {SLOTS.map((label, idx) => (
                  <option key={idx} value={idx}>
                    第 {idx + 1} 大节 ({label})
                  </option>
                ))}
              </select>
              <Input value={schedRoom} onChange={(e) => setSchedRoom(e.target.value)} placeholder="教室/实验室（如 AI-Lab-A301）" required />
              <Button type="submit" size="sm" disabled={submitting}>
                {submitting ? "排课中..." : "确认排课"}
              </Button>
            </form>
          </CardContent>
        </Card>
      )}

      {/* 教务课程目录（来源：lqedu-academic edu_course） */}
      <div className="space-y-2.5">
        <h2 className="text-sm font-semibold text-muted-foreground">
          教务课程目录（{courses.length} 门课程 · {schedules.length} 条排课 · {templates.length} 个实训模板）
        </h2>
        {courses.length === 0 ? (
          <Card>
            <CardContent className="py-8 text-center text-xs text-muted-foreground">
              暂无教务课程记录，点击右上角「新建课程」即可创建并关联班级与排课。
            </CardContent>
          </Card>
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {courses.map((c) => (
              <Card key={c.id} className="transition-shadow hover:shadow-md">
                <CardContent className="p-4">
                  <div className="flex items-center justify-between">
                    <div className="flex size-9 items-center justify-center rounded-lg bg-blue-100 dark:bg-blue-950">
                      <BookOpen className="size-4 text-blue-600" />
                    </div>
                    <Badge variant="default" className="text-[10px]">
                      {c.semester}
                    </Badge>
                  </div>
                  <h3 className="mt-3 text-sm font-semibold">{c.title}</h3>
                  <p className="mt-0.5 font-mono text-xs text-muted-foreground">{c.code}</p>
                  <div className="mt-3 flex flex-wrap gap-2 text-[11px] text-muted-foreground">
                    <span>{c.credits} 学分</span>
                    <span>·</span>
                    <span>{c.hours} 学时</span>
                    <span>·</span>
                    <span>{c.chapterCount} 章节</span>
                    <span>·</span>
                    <span>{c.classCount} 班级</span>
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        )}
      </div>

      {/* 教学班目录 */}
      <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-semibold text-muted-foreground">教学班目录（来源：lqedu-academic）</h2>
          <div className="flex items-center gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="搜索班级名称或编号..."
                className="h-8 w-52 pl-8 text-xs"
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

        {filteredClasses.length === 0 ? (
          <Card>
            <CardContent className="py-8 text-center text-xs text-muted-foreground">
              暂无匹配的教学班记录
            </CardContent>
          </Card>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {filteredClasses.map((cls) => (
              <Card key={cls.id}>
                <CardContent className="p-4">
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <p className="text-sm font-semibold">{cls.name}</p>
                      <p className="font-mono text-[11px] text-muted-foreground">{cls.code || cls.id.slice(0, 8)}</p>
                    </div>
                    <Badge variant="outline" className="text-[10px]">
                      {cls.status || "ACTIVE"}
                    </Badge>
                  </div>
                  <div className="mt-3 flex items-center gap-4 text-xs text-muted-foreground">
                    <span className="flex items-center gap-1">
                      <Users className="size-3.5" /> {cls.studentCount ?? 0} 名学生
                    </span>
                    <span className="flex items-center gap-1">
                      <FlaskConical className="size-3.5" /> {cls.teacherCount ?? 0} 位教师
                    </span>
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
