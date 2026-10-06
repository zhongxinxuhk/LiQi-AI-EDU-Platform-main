"use client";

import { useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Link } from "@/lib/navigation";
import {
  BookOpen,
  Search,
  Users,
  ChevronRight,
  GraduationCap,
  FlaskConical,
  Brain,
  Eye,
  ScanEye,
  Bot,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

interface StudentCourse {
  id: string;
  code?: string | null;
  name: string;
  description?: string | null;
  status: string;
  teacherCount: number;
  classCount: number;
  studentCount: number;
  teachers?: { userId: string; name: string; roleLabel?: string | null; status: string }[];
}

const COLOR_SCHEMES = [
  { icon: Brain, bg: "bg-blue-100 dark:bg-blue-950", color: "text-blue-600 dark:text-blue-400" },
  { icon: GraduationCap, bg: "bg-green-100 dark:bg-green-950", color: "text-green-600 dark:text-green-400" },
  { icon: BookOpen, bg: "bg-purple-100 dark:bg-purple-950", color: "text-purple-600 dark:text-purple-400" },
  { icon: Eye, bg: "bg-orange-100 dark:bg-orange-950", color: "text-orange-600 dark:text-orange-400" },
  { icon: ScanEye, bg: "bg-teal-100 dark:bg-teal-950", color: "text-teal-600 dark:text-teal-400" },
  { icon: FlaskConical, bg: "bg-pink-100 dark:bg-pink-950", color: "text-pink-600 dark:text-pink-400" },
  { icon: Bot, bg: "bg-indigo-100 dark:bg-indigo-950", color: "text-indigo-600 dark:text-indigo-400" },
];

function schemeFor(id: string) {
  const index = Math.abs(id.split("").reduce((sum, char) => sum + char.charCodeAt(0), 0)) % COLOR_SCHEMES.length;
  return COLOR_SCHEMES[index];
}

export default function CoursesContent() {
  const t = getTranslations("Student");
  const [courses, setCourses] = useState<StudentCourse[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [searchQuery, setSearchQuery] = useState("");

  useEffect(() => {
    let cancelled = false;
    (async () => {
      setLoading(true);
      setError("");
      try {
        const response = await fetch("/api/student/courses", {
          cache: "no-store",
          credentials: "include",
        });
        const body = await response.json();
        if (!response.ok) {
          throw new Error(body.message ?? t("courses.loadFailed"));
        }
        if (!cancelled) {
          setCourses(Array.isArray(body) ? body : []);
        }
      } catch (err) {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : t("courses.loadFailed"));
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [t]);

  const filteredCourses = courses.filter((course) => {
    const query = searchQuery.toLowerCase().trim();
    if (!query) return true;
    const teacherNames = (course.teachers ?? []).map((teacher) => teacher.name).join(" ");
    return (
      course.name.toLowerCase().includes(query) ||
      (course.code ?? "").toLowerCase().includes(query) ||
      teacherNames.toLowerCase().includes(query)
    );
  });

  return (
    <div className="space-y-6">
      {/* 搜索 */}
      <div className="relative">
        <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
        <Input
          placeholder={t("courses.searchPlaceholder")}
          className="h-9 pl-9"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
        />
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

      {/* 课程卡片网格 */}
      {loading ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <BookOpen className="mb-3 size-10 animate-pulse opacity-40" />
          <p className="text-sm">{t("courses.loading")}</p>
        </div>
      ) : filteredCourses.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <BookOpen className="mb-3 size-10 opacity-40" />
          <p className="text-sm">
            {courses.length === 0 ? t("courses.noCourses") : t("courses.noMatchedCourses")}
          </p>
        </div>
      ) : (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {filteredCourses.map((course) => {
            const scheme = schemeFor(course.id);
            const Icon = scheme.icon;
            const teacherNames = (course.teachers ?? []).map((teacher) => teacher.name).join("、");

            return (
              <Card key={course.id} className="group overflow-hidden transition-shadow hover:shadow-lg">
                {/* 彩色顶部区域 */}
                <div className={cn("flex h-28 items-center justify-center", scheme.bg)}>
                  <Icon className={cn("size-12 opacity-80", scheme.color)} />
                </div>

                <CardContent className="space-y-3 p-5">
                  {/* 标题与状态 */}
                  <div className="flex items-start justify-between gap-2">
                    <h3 className="text-sm font-semibold leading-snug line-clamp-1">
                      {course.name}
                    </h3>
                    <Badge variant={course.status === "ACTIVE" ? "default" : "outline"} className="shrink-0 text-[10px]">
                      {course.status === "ACTIVE" ? t("courses.status.inProgress") : course.status}
                    </Badge>
                  </div>

                  {/* 教师 */}
                  <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                    <Users className="size-3" />
                    {t("courses.teacherWithNames", { names: teacherNames || t("courses.teacherUnassigned") })}
                  </p>

                  {/* 描述 */}
                  <p className="line-clamp-2 min-h-8 text-xs text-muted-foreground">
                    {course.description || t("courses.noDescription")}
                  </p>

                  {/* 基础统计 */}
                  <div className="flex items-center gap-3 border-t pt-3 text-xs text-muted-foreground">
                    <span className="flex items-center gap-1">
                      <Users className="size-3" />
                      {t("courses.studentCount", { count: course.studentCount })}
                    </span>
                    <span className="truncate font-mono">{course.code ?? course.id}</span>
                  </div>

                  {/* 进入课程 */}
                  <Link href={`/student/courses/${course.id}`} className="block">
                    <Button variant="outline" size="sm" className="mt-1 w-full justify-between">
                      {t("courses.enterCourse")}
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
