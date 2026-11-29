import { useTranslations } from "@/lib/static-translations";
import Link from "next/link";
import {
  AlertTriangle,
  ArrowUpRight,
  BarChart3,
  BookOpen,
  ChevronRight,
  ClipboardList,
  FlaskConical,
  TrendingUp,
  Users,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

const STATS = [
  { icon: BookOpen, labelKey: "activeCourses", value: "8", delta: "+2", tone: "blue", bars: [35, 45, 60, 54, 70, 76, 82] },
  { icon: FlaskConical, labelKey: "activeExperiments", value: "24", delta: "+6", tone: "green", bars: [42, 38, 55, 61, 66, 74, 78] },
  { icon: Users, labelKey: "totalStudents", value: "386", delta: "+18", tone: "purple", bars: [48, 52, 58, 63, 66, 72, 80] },
  { icon: TrendingUp, labelKey: "avgCompletion", value: "72%", delta: "+5.2%", tone: "amber", bars: [30, 44, 52, 59, 63, 69, 72] },
] as const;

const GRADING_TASKS = [
  { course: "深度学习原理与实践", task: "CNN 图像分类实验", count: 42, deadline: "明天截止" },
  { course: "Python 机器学习", task: "线性回归作业", count: 38, deadline: "3 天后截止" },
  { course: "NLP 基础", task: "文本分类实验", count: 35, deadline: "5 天后截止" },
  { course: "大模型应用开发", task: "Prompt 工程实训", count: 28, deadline: "下周截止" },
];

const STUDENT_ALERTS = [
  { name: "王同学", id: "2024010023", reason: "连续 3 次实验未提交", severity: "high" },
  { name: "张同学", id: "2024010045", reason: "期中成绩低于 40 分", severity: "high" },
  { name: "刘同学", id: "2024010012", reason: "连续 2 周未登录平台", severity: "medium" },
  { name: "陈同学", id: "2024010067", reason: "实验完成率低于 30%", severity: "medium" },
];

const COURSES = [
  { title: "深度学习原理与实践", students: 68, experiments: 6, completion: 78, status: "active" },
  { title: "Python 机器学习", students: 56, experiments: 5, completion: 71, status: "active" },
  { title: "大模型应用开发", students: 42, experiments: 4, completion: 64, status: "active" },
  { title: "计算机视觉基础", students: 38, experiments: 3, completion: 0, status: "draft" },
];

export default async function TeacherDashboardPage() {
  return <DashboardContent />;
}

function DashboardContent() {
  const t = useTranslations("Teacher.dashboard");

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <Badge variant="secondary" className="mb-3">Teaching Workspace</Badge>
            <h1 className="text-2xl font-semibold tracking-tight">教学工作台</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-muted-foreground">
              聚合课程运行、实验发布、批改任务和学情预警，帮助教师快速处理本周教学事项。
            </p>
          </div>
          <div className="grid min-w-[320px] grid-cols-3 gap-2">
            {[
              ["待批改", "143"],
              ["预警学生", "18"],
              ["平均完成", "72%"],
            ].map(([label, value]) => (
              <div key={label} className="rounded-xl border border-border/70 bg-background/50 px-3 py-2 text-center">
                <p className="text-sm font-semibold">{value}</p>
                <p className="text-[11px] text-muted-foreground">{label}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {STATS.map((stat) => (
          <StatCard key={stat.labelKey} label={t(stat.labelKey)} {...stat} />
        ))}
      </section>

      <section className="grid gap-4 xl:grid-cols-2">
        <div className="console-panel">
          <PanelHeader icon={ClipboardList} title={t("pendingGrading")} href="/teacher/grading" viewAll={t("viewAll")} />
          <div className="mt-4 space-y-3">
            {GRADING_TASKS.map((item) => (
              <div key={item.task} className="console-status-row flex items-center gap-3 p-3">
                <span className="console-icon-tile text-amber-600">
                  <ClipboardList className="size-4" />
                </span>
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">{item.task}</p>
                  <p className="text-xs text-muted-foreground">{item.course}</p>
                </div>
                <div className="text-right">
                  <Badge variant="secondary">{item.count} 份</Badge>
                  <p className="mt-1 text-[11px] text-muted-foreground">{item.deadline}</p>
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={AlertTriangle} title={t("studentAlerts")} href="/teacher/monitor" viewAll={t("viewAll")} />
          <div className="mt-4 space-y-3">
            {STUDENT_ALERTS.map((alert) => (
              <div key={alert.id} className="console-status-row flex items-center gap-3 p-3">
                <span className={`size-2.5 shrink-0 rounded-full ${alert.severity === "high" ? "bg-red-500" : "bg-amber-500"}`} />
                <div className="min-w-0 flex-1">
                  <p className="text-sm font-medium">{alert.name} ({alert.id})</p>
                  <p className="text-xs text-muted-foreground">{alert.reason}</p>
                </div>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="grid gap-4 xl:grid-cols-[1.1fr_0.9fr]">
        <div className="console-panel">
          <PanelHeader icon={BookOpen} title={t("recentCourses")} href="/teacher/courses" viewAll={t("viewAll")} />
          <div className="mt-4 grid gap-3 md:grid-cols-2">
            {COURSES.map((course) => (
              <div key={course.title} className="console-module-card">
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-semibold">{course.title}</p>
                    <p className="mt-1 text-xs text-muted-foreground">
                      {course.students} 人 · {course.experiments} 个实验
                    </p>
                  </div>
                  <Badge variant={course.status === "active" ? "default" : "secondary"} className="text-[10px]">
                    {course.status === "active" ? t("status.published") : t("status.draft")}
                  </Badge>
                </div>
                <div className="mt-4 flex items-center gap-3">
                  <div className="h-2 flex-1 overflow-hidden rounded-full bg-muted">
                    <div className="h-full rounded-full bg-emerald-500" style={{ width: `${course.completion}%` }} />
                  </div>
                  <span className="text-xs text-muted-foreground">{course.completion}%</span>
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={BarChart3} title={t("activityTrend")} viewAll={t("last7Days")} />
          <div className="mt-5 flex h-48 items-end gap-3">
            {[45, 62, 58, 75, 82, 68, 90].map((height, index) => (
              <div key={height} className="flex flex-1 flex-col items-center gap-2">
                <div className="flex w-full items-end rounded-xl bg-muted/70 p-1" style={{ height: `${height}%` }}>
                  <div className="w-full rounded-lg bg-gradient-to-t from-emerald-500 to-sky-400" style={{ height: "100%" }} />
                </div>
                <span className="text-[10px] text-muted-foreground">
                  {["一", "二", "三", "四", "五", "六", "日"][index]}
                </span>
              </div>
            ))}
          </div>
          <div className="mt-4 grid grid-cols-3 gap-2">
            {[
              ["活跃班级", "12"],
              ["提交率", "81%"],
              ["通过率", "76%"],
            ].map(([label, value]) => (
              <div key={label} className="rounded-xl border border-border/70 bg-background/50 px-3 py-2 text-center">
                <p className="text-sm font-semibold">{value}</p>
                <p className="text-[11px] text-muted-foreground">{label}</p>
              </div>
            ))}
          </div>
        </div>
      </section>
    </div>
  );
}

function StatCard({
  icon: Icon,
  label,
  value,
  delta,
  tone,
  bars,
}: {
  icon: typeof BookOpen;
  label: string;
  value: string;
  delta: string;
  tone: "blue" | "green" | "purple" | "amber";
  bars: readonly number[];
}) {
  return (
    <div className="console-metric">
      <div className="flex items-start justify-between gap-3">
        <span className={`console-icon-tile ${toneText(tone)}`}>
          <Icon className="size-5" />
        </span>
        <Badge variant="outline" className="gap-1">
          <ArrowUpRight className="size-3" />
          {delta}
        </Badge>
      </div>
      <div className="mt-4 flex items-end justify-between gap-4">
        <div>
          <p className="text-2xl font-semibold tracking-tight">{value}</p>
          <p className="mt-1 text-xs text-muted-foreground">{label}</p>
        </div>
        <div className="console-sparkline w-24">
          {bars.map((height, index) => (
            <span key={`${height}-${index}`} style={{ height: `${height}%` }} />
          ))}
        </div>
      </div>
    </div>
  );
}

function PanelHeader({
  icon: Icon,
  title,
  href,
  viewAll,
}: {
  icon: typeof BookOpen;
  title: string;
  href?: string;
  viewAll?: string;
}) {
  const content = (
    <Button variant="ghost" size="sm" className="gap-1">
      {viewAll}
      {href && <ChevronRight className="size-3" />}
    </Button>
  );
  return (
    <div className="flex items-center justify-between gap-3">
      <div className="flex items-center gap-3">
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
        <h2 className="text-base font-semibold">{title}</h2>
      </div>
      {viewAll && (href ? <Link href={href}>{content}</Link> : content)}
    </div>
  );
}

function toneText(tone: string) {
  return tone === "blue" ? "text-sky-600" : tone === "green" ? "text-emerald-600" : tone === "amber" ? "text-amber-600" : "text-violet-600";
}
