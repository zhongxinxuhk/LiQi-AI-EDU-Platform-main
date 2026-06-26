import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import {
  BarChart3,
  Search,
  Download,
  Filter,
  TrendingUp,
  TrendingDown,
  CheckCircle,
  Clock,
  AlertCircle,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Separator } from "@/components/ui/separator";

type Props = { params: Promise<{ locale: string }> };

export default async function TeacherGradingPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <GradingContent />;
}

function GradingContent() {
  const t = useTranslations("Teacher.grading");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button variant="outline" className="gap-2">
          <Download className="size-4" />
          {t("exportGrades")}
        </Button>
      </div>

      {/* 统计卡片 */}
      <div className="grid gap-4 sm:grid-cols-3">
        <Card>
          <CardContent className="flex items-center gap-4 p-4">
            <div className="flex size-12 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950">
              <CheckCircle className="size-6 text-green-600" />
            </div>
            <div>
              <p className="text-2xl font-bold">1,240</p>
              <p className="text-xs text-muted-foreground">{t("graded")}</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-4 p-4">
            <div className="flex size-12 items-center justify-center rounded-xl bg-orange-100 dark:bg-orange-950">
              <Clock className="size-6 text-orange-600" />
            </div>
            <div>
              <p className="text-2xl font-bold">143</p>
              <p className="text-xs text-muted-foreground">{t("pending")}</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-4 p-4">
            <div className="flex size-12 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
              <TrendingUp className="size-6 text-blue-600" />
            </div>
            <div>
              <p className="text-2xl font-bold">76.5</p>
              <p className="text-xs text-muted-foreground">{t("avgScore")}</p>
            </div>
          </CardContent>
        </Card>
      </div>

      {/* 成绩分布 */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <BarChart3 className="size-4 text-primary" />
            {t("scoreDistribution")}
          </CardTitle>
          <Badge variant="secondary" className="text-[11px]">{t("thisSemester")}</Badge>
        </CardHeader>
        <CardContent>
          <div className="flex h-32 items-end gap-2">
            {[
              { label: "0-59", count: 12, color: "bg-red-500" },
              { label: "60-69", count: 28, color: "bg-orange-500" },
              { label: "70-79", count: 45, color: "bg-yellow-500" },
              { label: "80-89", count: 62, color: "bg-green-500" },
              { label: "90-100", count: 38, color: "bg-blue-500" },
            ].map((bar) => (
              <div key={bar.label} className="flex flex-1 flex-col items-center gap-1">
                <span className="text-xs font-medium">{bar.count}</span>
                <div className={`w-full rounded-t-md ${bar.color}`} style={{ height: `${(bar.count / 62) * 100}%` }} />
                <span className="text-[10px] text-muted-foreground">{bar.label}</span>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>

      {/* 课程成绩列表 */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="text-base">{t("courseGrades")}</CardTitle>
          <div className="flex gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input placeholder={t("searchStudent")} className="h-8 w-48 pl-8 text-xs" />
            </div>
            <Button variant="outline" size="sm" className="gap-1">
              <Filter className="size-3" /> {t("filter")}
            </Button>
          </div>
        </CardHeader>
        <CardContent>
          <div className="space-y-2">
            {[
              { name: "深度学习原理与实践", students: 68, avg: 78, passRate: "92%", trend: "up" },
              { name: "Python 机器学习", students: 56, avg: 82, passRate: "96%", trend: "up" },
              { name: "大语言模型应用开发", students: 42, avg: 75, passRate: "88%", trend: "down" },
              { name: "计算机视觉基础", students: 38, avg: 80, passRate: "94%", trend: "up" },
            ].map((course, i) => (
              <div key={i} className="flex items-center gap-4 rounded-lg border p-3 transition-colors hover:bg-accent">
                <div className="flex-1">
                  <p className="text-sm font-medium">{course.name}</p>
                  <p className="text-xs text-muted-foreground">{course.students} 名学生</p>
                </div>
                <div className="text-center">
                  <p className="text-lg font-bold">{course.avg}</p>
                  <p className="text-xs text-muted-foreground">{t("avgScore")}</p>
                </div>
                <div className="text-center">
                  <p className="text-lg font-bold text-green-600">{course.passRate}</p>
                  <p className="text-xs text-muted-foreground">{t("passRate")}</p>
                </div>
                {course.trend === "up" ? (
                  <TrendingUp className="size-4 text-green-500" />
                ) : (
                  <TrendingDown className="size-4 text-red-500" />
                )}
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
