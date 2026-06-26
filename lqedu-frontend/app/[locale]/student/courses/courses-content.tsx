"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import {
  BookOpen,
  Search,
  Filter,
  Clock,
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
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

/* ── Mock 课程数据 ── */
const COURSES = [
  {
    id: "1",
    title: "深度学习原理与实践",
    teacher: "李教授",
    progress: 72,
    chapters: 12,
    experiments: 6,
    status: "inProgress",
    colorScheme: {
      bg: "bg-blue-100 dark:bg-blue-950",
      icon: "text-blue-600 dark:text-blue-400",
      accent: "bg-blue-600",
    },
    icon: Brain,
  },
  {
    id: "2",
    title: "Python 机器学习",
    teacher: "王老师",
    progress: 45,
    chapters: 10,
    experiments: 5,
    status: "inProgress",
    colorScheme: {
      bg: "bg-green-100 dark:bg-green-950",
      icon: "text-green-600 dark:text-green-400",
      accent: "bg-green-600",
    },
    icon: GraduationCap,
  },
  {
    id: "3",
    title: "大语言模型应用开发",
    teacher: "张教授",
    progress: 30,
    chapters: 8,
    experiments: 4,
    status: "inProgress",
    colorScheme: {
      bg: "bg-purple-100 dark:bg-purple-950",
      icon: "text-purple-600 dark:text-purple-400",
      accent: "bg-purple-600",
    },
    icon: BookOpen,
  },
  {
    id: "4",
    title: "计算机视觉基础",
    teacher: "刘老师",
    progress: 88,
    chapters: 9,
    experiments: 3,
    status: "inProgress",
    colorScheme: {
      bg: "bg-orange-100 dark:bg-orange-950",
      icon: "text-orange-600 dark:text-orange-400",
      accent: "bg-orange-600",
    },
    icon: Eye,
  },
  {
    id: "5",
    title: "自然语言处理",
    teacher: "陈教授",
    progress: 15,
    chapters: 11,
    experiments: 5,
    status: "inProgress",
    colorScheme: {
      bg: "bg-teal-100 dark:bg-teal-950",
      icon: "text-teal-600 dark:text-teal-400",
      accent: "bg-teal-600",
    },
    icon: ScanEye,
  },
  {
    id: "6",
    title: "AI Agent 工程实训",
    teacher: "赵老师",
    progress: 0,
    chapters: 6,
    experiments: 8,
    status: "notStarted",
    colorScheme: {
      bg: "bg-pink-100 dark:bg-pink-950",
      icon: "text-pink-600 dark:text-pink-400",
      accent: "bg-pink-600",
    },
    icon: Bot,
  },
];

type FilterKey = "all" | "inProgress" | "completed";

export default function CoursesContent() {
  const t = useTranslations("Student");
  const [activeFilter, setActiveFilter] = useState<FilterKey>("all");
  const [searchQuery, setSearchQuery] = useState("");

  /* ── 筛选逻辑 ── */
  const filteredCourses = COURSES.filter((course) => {
    const matchesSearch = course.title
      .toLowerCase()
      .includes(searchQuery.toLowerCase());

    if (activeFilter === "all") return matchesSearch;
    if (activeFilter === "completed") return matchesSearch && course.progress === 100;
    if (activeFilter === "inProgress")
      return matchesSearch && course.progress > 0 && course.progress < 100;
    return matchesSearch;
  });

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* ── 页面标题 ── */}
      <div>
        <h1 className="flex items-center gap-2 text-2xl font-bold">
          <BookOpen className="size-6 text-primary" />
          {t("courses.title")}
        </h1>
        <p className="mt-1 text-sm text-muted-foreground">
          {t("courses.subtitle")}
        </p>
      </div>

      {/* ── 搜索与筛选 ── */}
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
          <Button
            variant={activeFilter === "all" ? "default" : "outline"}
            size="sm"
            onClick={() => setActiveFilter("all")}
          >
            <Filter className="size-3.5" />
            {t("courses.filter.all")}
          </Button>
          <Button
            variant={activeFilter === "inProgress" ? "default" : "outline"}
            size="sm"
            onClick={() => setActiveFilter("inProgress")}
          >
            <Clock className="size-3.5" />
            {t("courses.filter.inProgress")}
          </Button>
          <Button
            variant={activeFilter === "completed" ? "default" : "outline"}
            size="sm"
            onClick={() => setActiveFilter("completed")}
          >
            {t("courses.filter.completed")}
          </Button>
        </div>
      </div>

      {/* ── 课程卡片网格 ── */}
      {filteredCourses.length === 0 ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <BookOpen className="size-10 mb-3 opacity-40" />
          <p className="text-sm">暂无匹配的课程</p>
        </div>
      ) : (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {filteredCourses.map((course) => {
            const Icon = course.icon;
            const statusKey =
              course.progress === 100
                ? "completed"
                : course.progress > 0
                  ? "inProgress"
                  : "notStarted";

            return (
              <Card
                key={course.id}
                className="group cursor-pointer overflow-hidden transition-shadow hover:shadow-lg"
              >
                {/* 彩色顶部区域 */}
                <div
                  className={cn(
                    "flex h-28 items-center justify-center",
                    course.colorScheme.bg
                  )}
                >
                  <Icon
                    className={cn("size-12 opacity-80", course.colorScheme.icon)}
                  />
                </div>

                <CardContent className="space-y-3 p-5">
                  {/* 标题与状态 */}
                  <div className="flex items-start justify-between gap-2">
                    <h3 className="text-sm font-semibold leading-snug line-clamp-1">
                      {course.title}
                    </h3>
                    <Badge
                      variant={
                        statusKey === "completed"
                          ? "default"
                          : statusKey === "inProgress"
                            ? "secondary"
                            : "outline"
                      }
                      className="shrink-0 text-[10px]"
                    >
                      {t(`courses.status.${statusKey}`)}
                    </Badge>
                  </div>

                  {/* 教师 */}
                  <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                    <Users className="size-3" />
                    {t("courses.teacher")}：{course.teacher}
                  </p>

                  {/* 章节与实验 */}
                  <div className="flex items-center gap-3 text-xs text-muted-foreground">
                    <span className="flex items-center gap-1">
                      <BookOpen className="size-3" />
                      {course.chapters} {t("courses.chapters")}
                    </span>
                    <span className="flex items-center gap-1">
                      <FlaskConical className="size-3" />
                      {course.experiments} {t("courses.experiments")}
                    </span>
                  </div>

                  {/* 进度条 */}
                  <div>
                    <div className="mb-1 flex items-center justify-between text-xs">
                      <span className="text-muted-foreground">
                        {t("courses.progress")}
                      </span>
                      <span className="font-medium">{course.progress}%</span>
                    </div>
                    <div className="h-2 w-full overflow-hidden rounded-full bg-muted">
                      <div
                        className={cn(
                          "h-full rounded-full transition-all",
                          course.colorScheme.accent
                        )}
                        style={{ width: `${course.progress}%` }}
                      />
                    </div>
                  </div>

                  {/* 进入课程按钮 */}
                  <Button
                    variant="outline"
                    size="sm"
                    className="mt-1 w-full justify-between"
                  >
                    {t("courses.enterCourse")}
                    <ChevronRight className="size-4 transition-transform group-hover:translate-x-0.5" />
                  </Button>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
