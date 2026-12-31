"use client";

import { useEffect, useState } from "react";
import { Award, BookOpen, GraduationCap, TrendingUp } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

interface StudentDashboardData {
  summary: {
    availableLabs: number;
    inProgressLabs: number;
    completedLabs: number;
    classCount: number;
    avgScore: number | null;
  };
  submissions: Array<{
    id: string;
    templateTitle: string;
    courseCode: string;
    status: string;
    score: number | null;
    maxScore: number;
    feedback: string | null;
    evaluatedAt: string | null;
    createdAt: string;
  }>;
}

function scoreColor(score: number) {
  if (score >= 90) return "text-emerald-600 dark:text-emerald-400";
  if (score >= 80) return "text-blue-600 dark:text-blue-400";
  if (score >= 70) return "text-amber-600 dark:text-amber-400";
  return "text-red-600 dark:text-red-400";
}

function scoreBadgeVariant(score: number): "default" | "secondary" | "outline" {
  if (score >= 90) return "default";
  if (score >= 80) return "secondary";
  return "outline";
}

export function ProfileLearningPanels() {
  const [data, setData] = useState<StudentDashboardData | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    fetch("/api/dashboard/student", { cache: "no-store" })
      .then((res) => (res.ok ? res.json() : null))
      .then((json) => {
        if (active && json) setData(json as StudentDashboardData);
      })
      .catch(() => {})
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  const submissions = data?.submissions ?? [];
  const graded = submissions.filter((s) => s.status === "GRADED" && s.score != null);

  return (
    <>
      <div className="space-y-6">
        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2 text-base">
              <Award className="size-4 text-primary" />
              学业与实验成绩
            </CardTitle>
          </CardHeader>
          <CardContent>
            <div className="grid grid-cols-3 gap-4">
              <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                <TrendingUp className="mb-1 size-5 text-emerald-500" />
                <span className="text-2xl font-bold text-foreground">
                  {data?.summary.avgScore ?? "-"}
                </span>
                <span className="text-xs text-muted-foreground">平均得分</span>
              </div>
              <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                <BookOpen className="mb-1 size-5 text-blue-500" />
                <span className="text-2xl font-bold text-foreground">
                  {data?.summary.completedLabs ?? 0}
                  <span className="text-sm font-normal text-muted-foreground">
                    /{data?.summary.availableLabs ?? 0}
                  </span>
                </span>
                <span className="text-xs text-muted-foreground">已完成实验</span>
              </div>
              <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                <GraduationCap className="mb-1 size-5 text-purple-500" />
                <span className="text-2xl font-bold text-foreground">
                  {data?.summary.classCount ?? 0}
                </span>
                <span className="text-xs text-muted-foreground">关联班级</span>
              </div>
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2 text-base">
              <BookOpen className="size-4 text-primary" />
              已评测实验成绩
            </CardTitle>
          </CardHeader>
          <CardContent>
            {loading ? (
              <p className="text-xs text-muted-foreground">正在加载成绩记录…</p>
            ) : graded.length === 0 ? (
              <p className="text-xs text-muted-foreground">暂无已评测成绩，完成实验提交与自动评测后将在此展示。</p>
            ) : (
              <div className="space-y-2.5">
                {graded.slice(0, 8).map((item) => {
                  const pct = item.maxScore > 0 ? Math.round(((item.score ?? 0) / item.maxScore) * 100) : 0;
                  return (
                    <div
                      key={item.id}
                      className="flex items-center justify-between rounded-lg p-2.5 transition-colors hover:bg-accent"
                    >
                      <div>
                        <p className="text-sm font-medium">{item.templateTitle}</p>
                        <p className="text-xs text-muted-foreground">{item.courseCode}</p>
                      </div>
                      <Badge variant={scoreBadgeVariant(pct)} className={cn("text-sm font-semibold", scoreColor(pct))}>
                        {item.score}/{item.maxScore}
                      </Badge>
                    </div>
                  );
                })}
              </div>
            )}
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <TrendingUp className="size-4 text-primary" />
            实验学习轨迹
          </CardTitle>
        </CardHeader>
        <CardContent>
          {loading ? (
            <p className="text-xs text-muted-foreground">正在加载学习轨迹…</p>
          ) : submissions.length === 0 ? (
            <p className="text-xs text-muted-foreground">暂无实验轨迹记录。</p>
          ) : (
            <div className="relative space-y-0">
              <div className="absolute bottom-2 left-[11px] top-2 w-px bg-border" />
              {submissions.slice(0, 8).map((item, i) => (
                <div key={item.id} className="relative flex items-start gap-4 pb-5 last:pb-0">
                  <div
                    className={cn(
                      "relative z-10 mt-1 size-[22px] shrink-0 rounded-full border-2",
                      i === 0 ? "border-primary bg-primary/20" : "border-border bg-background"
                    )}
                  >
                    <div className={cn("absolute inset-1 rounded-full", i === 0 ? "bg-primary" : "bg-muted-foreground/30")} />
                  </div>
                  <div className="flex-1 pt-0.5">
                    <p className={cn("text-sm", i === 0 ? "font-medium" : "text-foreground/80")}>
                      {item.status === "GRADED"
                        ? `完成评测《${item.templateTitle}》（得分 ${item.score}/${item.maxScore}）`
                        : item.status === "SUBMITTED"
                          ? `已提交实验《${item.templateTitle}》`
                          : `启动实验《${item.templateTitle}》`}
                    </p>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {new Date(item.evaluatedAt || item.createdAt).toLocaleString("zh-CN")}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </>
  );
}
