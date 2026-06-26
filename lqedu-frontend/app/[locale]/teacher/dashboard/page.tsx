import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import Link from "next/link";
import {
  BookOpen,
  FlaskConical,
  Users,
  AlertTriangle,
  CheckCircle,
  Clock,
  TrendingUp,
  ChevronRight,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

type Props = {
  params: Promise<{ locale: string }>;
};

export default async function TeacherDashboardPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <DashboardContent />;
}

function DashboardContent() {
  const t = useTranslations("Teacher.dashboard");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* 统计卡片 */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[
          { icon: BookOpen, label: t("activeCourses"), value: "8", color: "text-blue-500" },
          { icon: FlaskConical, label: t("activeExperiments"), value: "24", color: "text-green-500" },
          { icon: Users, label: t("totalStudents"), value: "386", color: "text-purple-500" },
          { icon: TrendingUp, label: t("avgCompletion"), value: "72%", color: "text-orange-500" },
        ].map((stat) => {
          const Icon = stat.icon;
          return (
            <Card key={stat.label}>
              <CardContent className="flex items-center gap-4 p-4">
                <div className="flex size-12 items-center justify-center rounded-xl bg-muted">
                  <Icon className={`size-6 ${stat.color}`} />
                </div>
                <div>
                  <p className="text-2xl font-bold">{stat.value}</p>
                  <p className="text-xs text-muted-foreground">{stat.label}</p>
                </div>
              </CardContent>
            </Card>
          );
        })}
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        {/* 待批改任务 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <AlertTriangle className="size-4 text-orange-500" />
              {t("pendingGrading")}
            </CardTitle>
            <Link href="/teacher/grading">
              <Button variant="ghost" size="sm" className="gap-1">
                {t("viewAll")} <ChevronRight className="size-3" />
              </Button>
            </Link>
          </CardHeader>
          <CardContent>
            <div className="space-y-3">
              {[
                { course: "深度学习原理与实践", task: "CNN 图像分类实验", count: 42, deadline: "明天截止" },
                { course: "Python 机器学习", task: "线性回归作业", count: 38, deadline: "3 天后截止" },
                { course: "NLP 基础", task: "文本分类实验", count: 35, deadline: "5 天后截止" },
                { course: "大模型应用开发", task: "Prompt 工程实训", count: 28, deadline: "下周截止" },
              ].map((item, i) => (
                <div key={i} className="flex items-center gap-3 rounded-lg p-2 transition-colors hover:bg-accent">
                  <div className="flex-1">
                    <p className="text-sm font-medium">{item.task}</p>
                    <p className="text-xs text-muted-foreground">{item.course}</p>
                  </div>
                  <div className="text-right">
                    <Badge variant="secondary">{item.count} 份</Badge>
                    <p className="mt-0.5 text-xs text-muted-foreground">{item.deadline}</p>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>

        {/* 学情预警 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <AlertTriangle className="size-4 text-red-500" />
              {t("studentAlerts")}
            </CardTitle>
            <Link href="/teacher/monitor">
              <Button variant="ghost" size="sm" className="gap-1">
                {t("viewAll")} <ChevronRight className="size-3" />
              </Button>
            </Link>
          </CardHeader>
          <CardContent>
            <div className="space-y-3">
              {[
                { name: "王同学", id: "2024010023", reason: "连续 3 次实验未提交", severity: "high" },
                { name: "张同学", id: "2024010045", reason: "期中成绩低于 40 分", severity: "high" },
                { name: "刘同学", id: "2024010012", reason: "连续 2 周未登录平台", severity: "medium" },
                { name: "陈同学", id: "2024010067", reason: "实验完成率低于 30%", severity: "medium" },
              ].map((alert, i) => (
                <div key={i} className="flex items-center gap-3 rounded-lg p-2 transition-colors hover:bg-accent">
                  <div className={`size-2 shrink-0 rounded-full ${alert.severity === "high" ? "bg-red-500" : "bg-yellow-500"}`} />
                  <div className="flex-1">
                    <p className="text-sm font-medium">{alert.name} ({alert.id})</p>
                    <p className="text-xs text-muted-foreground">{alert.reason}</p>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>

      {/* 最近课程 */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <BookOpen className="size-4 text-primary" />
            {t("recentCourses")}
          </CardTitle>
          <Link href="/teacher/courses">
            <Button variant="ghost" size="sm" className="gap-1">
              {t("viewAll")} <ChevronRight className="size-3" />
            </Button>
          </Link>
        </CardHeader>
        <CardContent>
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {[
              { title: "深度学习原理与实践", students: 68, experiments: 6, status: "active" },
              { title: "Python 机器学习", students: 56, experiments: 5, status: "active" },
              { title: "大模型应用开发", students: 42, experiments: 4, status: "active" },
              { title: "计算机视觉基础", students: 38, experiments: 3, status: "draft" },
            ].map((course, i) => (
              <div key={i} className="cursor-pointer rounded-xl border p-4 transition-shadow hover:shadow-md">
                <div className="flex items-center justify-between">
                  <p className="text-sm font-medium line-clamp-1">{course.title}</p>
                  <Badge variant={course.status === "active" ? "default" : "secondary"} className="text-[10px]">
                    {course.status === "active" ? t("status.published") : t("status.draft")}
                  </Badge>
                </div>
                <div className="mt-3 flex items-center gap-3 text-xs text-muted-foreground">
                  <span className="flex items-center gap-1"><Users className="size-3" /> {course.students} 人</span>
                  <span className="flex items-center gap-1"><FlaskConical className="size-3" /> {course.experiments} 个</span>
                </div>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>

      {/* 活跃度趋势 */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <TrendingUp className="size-4 text-primary" />
            {t("activityTrend")}
          </CardTitle>
          <Badge variant="secondary" className="text-[11px]">{t("last7Days")}</Badge>
        </CardHeader>
        <CardContent>
          <div className="flex h-32 items-end gap-2">
            {[45, 62, 58, 75, 82, 68, 90].map((height, i) => (
              <div key={i} className="flex flex-1 flex-col items-center gap-1">
                <div className="w-full rounded-t-md bg-emerald-500/20" style={{ height: `${height}%` }}>
                  <div className="h-full w-full rounded-t-md bg-emerald-500 transition-all" style={{ height: "100%" }} />
                </div>
                <span className="text-[10px] text-muted-foreground">
                  {["一", "二", "三", "四", "五", "六", "日"][i]}
                </span>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
