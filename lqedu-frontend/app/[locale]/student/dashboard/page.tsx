import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import {
  BookOpen,
  FlaskConical,
  Brain,
  ClipboardCheck,
  Trophy,
  Calendar,
  Bell,
  FileText,
  LayoutGrid,
  Clock,
  ChevronRight,
  Zap,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Separator } from "@/components/ui/separator";

type Props = {
  params: Promise<{ locale: string }>;
};

export default async function StudentDashboardPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <DashboardContent />;
}

/* ── 常用应用快捷入口 ── */
const QUICK_APPS = [
  { icon: BookOpen, labelKey: "dashboard.quick.courses", color: "text-blue-500" },
  { icon: FlaskConical, labelKey: "dashboard.quick.lab", color: "text-green-500" },
  { icon: Brain, labelKey: "dashboard.quick.ai", color: "text-purple-500" },
  { icon: ClipboardCheck, labelKey: "dashboard.quick.exam", color: "text-orange-500" },
  { icon: Trophy, labelKey: "dashboard.quick.competition", color: "text-yellow-500" },
  { icon: Calendar, labelKey: "dashboard.quick.schedule", color: "text-teal-500" },
] as const;

/* ── 模拟课程数据 ── */
const COURSES = [
  { id: "1", title: "深度学习原理与实践", teacher: "李教授", progress: 72, cover: "bg-blue-100 dark:bg-blue-950" },
  { id: "2", title: "Python 机器学习", teacher: "王老师", progress: 45, cover: "bg-green-100 dark:bg-green-950" },
  { id: "3", title: "大语言模型应用开发", teacher: "张教授", progress: 30, cover: "bg-purple-100 dark:bg-purple-950" },
  { id: "4", title: "计算机视觉基础", teacher: "刘老师", progress: 88, cover: "bg-orange-100 dark:bg-orange-950" },
  { id: "5", title: "自然语言处理", teacher: "陈教授", progress: 15, cover: "bg-teal-100 dark:bg-teal-950" },
  { id: "6", title: "AI Agent 工程实训", teacher: "赵老师", progress: 0, cover: "bg-pink-100 dark:bg-pink-950" },
];

/* ── 模拟通知数据 ── */
const NOTIFICATIONS = [
  { id: "1", title: "深度学习课程新增实验任务", time: "10 分钟前", unread: true },
  { id: "2", title: "Python 机器学习作业截止提醒", time: "1 小时前", unread: true },
  { id: "3", title: "系统维护通知：本周六 22:00-02:00", time: "3 小时前", unread: true },
  { id: "4", title: "大模型实训环境已分配完成", time: "昨天", unread: false },
  { id: "5", title: "计算机视觉期中成绩已发布", time: "2 天前", unread: false },
];

/* ── 模拟课表数据 ── */
const SCHEDULE_TODAY = [
  { time: "08:00-09:40", course: "深度学习原理与实践", room: "A301", type: "理论" },
  { time: "10:00-11:40", course: "Python 机器学习", room: "B205", type: "实验" },
  { time: "14:00-15:40", course: "大语言模型应用开发", room: "C102", type: "实训" },
  { time: "16:00-17:40", course: "AI Agent 工程实训", room: "D401", type: "实训" },
];

function DashboardContent() {
  const t = useTranslations("Student");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* ── 第一行：常用 + 应用中心 ── */}
      <div className="grid gap-6 lg:grid-cols-3">
        {/* 常用 */}
        <Card className="lg:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Zap className="size-4 text-primary" />
              {t("dashboard.favorites")}
            </CardTitle>
            <span className="text-xs text-muted-foreground cursor-pointer hover:text-primary">
              {t("dashboard.edit")}
            </span>
          </CardHeader>
          <CardContent>
            <div className="grid grid-cols-3 gap-4 sm:grid-cols-6">
              {QUICK_APPS.map((app) => {
                const Icon = app.icon;
                return (
                  <button
                    key={app.labelKey}
                    className="group flex flex-col items-center gap-2 rounded-xl p-3 transition-colors hover:bg-accent"
                  >
                    <div className="flex size-12 items-center justify-center rounded-xl bg-muted transition-transform group-hover:scale-105">
                      <Icon className={`size-6 ${app.color}`} />
                    </div>
                    <span className="text-xs font-medium text-foreground">
                      {t(app.labelKey)}
                    </span>
                  </button>
                );
              })}
            </div>
          </CardContent>
        </Card>

        {/* 应用中心 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <LayoutGrid className="size-4 text-primary" />
              {t("dashboard.appCenter")}
            </CardTitle>
            <span className="flex items-center gap-1 text-xs text-muted-foreground cursor-pointer hover:text-primary">
              {t("dashboard.viewAll")}
              <ChevronRight className="size-3" />
            </span>
          </CardHeader>
          <CardContent>
            <div className="grid grid-cols-2 gap-3">
              {[
                { name: "JupyterLab", desc: "在线编程" },
                { name: "VS Code Web", desc: "代码编辑" },
                { name: "模型训练", desc: "GPU 任务" },
                { name: "知识库", desc: "RAG 实验" },
              ].map((app) => (
                <button
                  key={app.name}
                  className="flex items-center gap-2 rounded-lg border p-3 text-left transition-colors hover:bg-accent"
                >
                  <div className="flex size-8 items-center justify-center rounded-md bg-primary/10 text-xs font-bold text-primary">
                    {app.name[0]}
                  </div>
                  <div>
                    <p className="text-xs font-medium">{app.name}</p>
                    <p className="text-[11px] text-muted-foreground">{app.desc}</p>
                  </div>
                </button>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>

      {/* ── 第二行：我的课程 + 课表 ── */}
      <div className="grid gap-6 lg:grid-cols-3">
        {/* 我的课程 */}
        <Card className="lg:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <BookOpen className="size-4 text-primary" />
              {t("dashboard.myCourses")}
            </CardTitle>
            <span className="flex items-center gap-1 text-xs text-muted-foreground cursor-pointer hover:text-primary">
              {t("dashboard.viewAll")}
              <ChevronRight className="size-3" />
            </span>
          </CardHeader>
          <CardContent>
            <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
              {COURSES.map((course) => (
                <div
                  key={course.id}
                  className="group cursor-pointer overflow-hidden rounded-xl border transition-shadow hover:shadow-md"
                >
                  <div className={`h-20 ${course.cover} flex items-center justify-center`}>
                    <BookOpen className="size-8 text-foreground/20" />
                  </div>
                  <div className="p-3">
                    <p className="text-sm font-medium line-clamp-1">
                      {course.title}
                    </p>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {course.teacher}
                    </p>
                    <div className="mt-2 flex items-center gap-2">
                      <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-muted">
                        <div
                          className="h-full rounded-full bg-primary transition-all"
                          style={{ width: `${course.progress}%` }}
                        />
                      </div>
                      <span className="text-[11px] text-muted-foreground">
                        {course.progress}%
                      </span>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>

        {/* 我的课表 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Calendar className="size-4 text-primary" />
              {t("dashboard.mySchedule")}
            </CardTitle>
            <Badge variant="secondary" className="text-[11px]">
              {t("dashboard.today")}
            </Badge>
          </CardHeader>
          <CardContent>
            <div className="space-y-3">
              {SCHEDULE_TODAY.map((item, i) => (
                <div key={i} className="flex items-start gap-3">
                  <div className="flex h-10 w-1 shrink-0 rounded-full bg-primary/20" />
                  <div className="flex-1">
                    <p className="text-sm font-medium">{item.course}</p>
                    <div className="flex items-center gap-2 text-xs text-muted-foreground">
                      <Clock className="size-3" />
                      <span>{item.time}</span>
                      <span>·</span>
                      <span>{item.room}</span>
                      <Badge variant="outline" className="text-[10px] px-1.5 py-0">
                        {item.type}
                      </Badge>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>

      {/* ── 第三行：通知 + 我的申请 ── */}
      <div className="grid gap-6 lg:grid-cols-2">
        {/* 通知 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Bell className="size-4 text-primary" />
              {t("dashboard.notifications")}
            </CardTitle>
            <span className="flex items-center gap-1 text-xs text-muted-foreground cursor-pointer hover:text-primary">
              {t("dashboard.viewAll")}
              <ChevronRight className="size-3" />
            </span>
          </CardHeader>
          <CardContent>
            <div className="space-y-3">
              {NOTIFICATIONS.map((n) => (
                <div
                  key={n.id}
                  className="flex items-start gap-3 rounded-lg p-2 transition-colors hover:bg-accent"
                >
                  <div
                    className={`mt-1.5 size-2 shrink-0 rounded-full ${
                      n.unread ? "bg-red-500" : "bg-muted-foreground/30"
                    }`}
                  />
                  <div className="flex-1">
                    <p className={`text-sm ${n.unread ? "font-medium" : "text-muted-foreground"}`}>
                      {n.title}
                    </p>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {n.time}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>

        {/* 我的申请 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <FileText className="size-4 text-primary" />
              {t("dashboard.myApplications")}
            </CardTitle>
            <span className="flex items-center gap-1 text-xs text-muted-foreground cursor-pointer hover:text-primary">
              {t("dashboard.viewAll")}
              <ChevronRight className="size-3" />
            </span>
          </CardHeader>
          <CardContent>
            <div className="space-y-3">
              {[
                { title: "GPU 资源申请 (A100 x1)", status: "approved", time: "2024-06-20" },
                { title: "实验环境续期申请", status: "pending", time: "2024-06-22" },
                { title: "竞赛团队组建申请", status: "approved", time: "2024-06-18" },
                { title: "模型微调任务申请", status: "rejected", time: "2024-06-15" },
              ].map((app, i) => (
                <div
                  key={i}
                  className="flex items-center gap-3 rounded-lg p-2 transition-colors hover:bg-accent"
                >
                  <div className="flex-1">
                    <p className="text-sm font-medium">{app.title}</p>
                    <p className="mt-0.5 text-xs text-muted-foreground">{app.time}</p>
                  </div>
                  <Badge
                    variant={
                      app.status === "approved"
                        ? "default"
                        : app.status === "pending"
                        ? "secondary"
                        : "destructive"
                    }
                    className="text-[11px]"
                  >
                    {app.status === "approved"
                      ? t("dashboard.status.approved")
                      : app.status === "pending"
                      ? t("dashboard.status.pending")
                      : t("dashboard.status.rejected")}
                  </Badge>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
