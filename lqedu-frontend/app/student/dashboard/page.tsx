import { useTranslations } from "@/lib/static-translations";
import {
  Bell,
  BookOpen,
  Brain,
  Calendar,
  ChevronRight,
  ClipboardCheck,
  Clock,
  FileText,
  FlaskConical,
  LayoutGrid,
  PlayCircle,
  Sparkles,
  Trophy,
  Zap,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";

const QUICK_APPS = [
  { icon: BookOpen, labelKey: "dashboard.quick.courses", value: "6 门", tone: "blue" },
  { icon: FlaskConical, labelKey: "dashboard.quick.lab", value: "12 个", tone: "green" },
  { icon: Brain, labelKey: "dashboard.quick.ai", value: "34 次", tone: "purple" },
  { icon: ClipboardCheck, labelKey: "dashboard.quick.exam", value: "3 项", tone: "amber" },
  { icon: Trophy, labelKey: "dashboard.quick.competition", value: "2 队", tone: "red" },
  { icon: Calendar, labelKey: "dashboard.quick.schedule", value: "4 节", tone: "teal" },
] as const;

const COURSES = [
  { id: "1", title: "深度学习原理与实践", teacher: "李教授", progress: 72, accent: "from-sky-500 to-blue-600" },
  { id: "2", title: "Python 机器学习", teacher: "王老师", progress: 45, accent: "from-emerald-500 to-teal-600" },
  { id: "3", title: "大语言模型应用开发", teacher: "张教授", progress: 30, accent: "from-violet-500 to-fuchsia-600" },
  { id: "4", title: "计算机视觉基础", teacher: "刘老师", progress: 88, accent: "from-amber-500 to-orange-600" },
  { id: "5", title: "自然语言处理", teacher: "陈教授", progress: 15, accent: "from-cyan-500 to-sky-600" },
  { id: "6", title: "AI Agent 工程实训", teacher: "赵老师", progress: 0, accent: "from-rose-500 to-pink-600" },
];

const NOTIFICATIONS = [
  { id: "1", title: "深度学习课程新增实验任务", time: "10 分钟前", unread: true },
  { id: "2", title: "Python 机器学习作业截止提醒", time: "1 小时前", unread: true },
  { id: "3", title: "系统维护通知：本周六 22:00-02:00", time: "3 小时前", unread: true },
  { id: "4", title: "大模型实训环境已分配完成", time: "昨天", unread: false },
  { id: "5", title: "计算机视觉期中成绩已发布", time: "2 天前", unread: false },
];

const SCHEDULE_TODAY = [
  { time: "08:00-09:40", course: "深度学习原理与实践", room: "A301", type: "理论" },
  { time: "10:00-11:40", course: "Python 机器学习", room: "B205", type: "实验" },
  { time: "14:00-15:40", course: "大语言模型应用开发", room: "C102", type: "实训" },
  { time: "16:00-17:40", course: "AI Agent 工程实训", room: "D401", type: "实训" },
];

const APPLICATIONS = [
  { title: "GPU 资源申请 (A100 x1)", status: "approved", time: "2024-06-20" },
  { title: "实验环境续期申请", status: "pending", time: "2024-06-22" },
  { title: "竞赛团队组建申请", status: "approved", time: "2024-06-18" },
  { title: "模型微调任务申请", status: "rejected", time: "2024-06-15" },
];

export default async function StudentDashboardPage() {
  return <DashboardContent />;
}

function DashboardContent() {
  const t = useTranslations("Student");

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-5 xl:flex-row xl:items-center xl:justify-between">
          <div>
            <Badge variant="secondary" className="mb-3">Learning Workspace</Badge>
            <h1 className="text-2xl font-semibold tracking-tight">学习控制台</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-muted-foreground">
              聚合课程、实验、AI 工具、课表和申请进度，快速进入当天最重要的学习任务。
            </p>
          </div>
          <div className="grid gap-2 sm:grid-cols-3">
            {[
              ["今日课程", "4"],
              ["待完成实验", "7"],
              ["AI 调用", "34"],
            ].map(([label, value]) => (
              <div key={label} className="rounded-xl border border-border/70 bg-background/50 px-4 py-3 text-center">
                <p className="text-lg font-semibold">{value}</p>
                <p className="text-[11px] text-muted-foreground">{label}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-6">
        {QUICK_APPS.map((app) => (
          <button key={app.labelKey} className="console-module-card group text-left transition-transform hover:-translate-y-0.5">
            <div className="flex items-start justify-between gap-3">
              <span className={`console-icon-tile ${toneText(app.tone)}`}>
                <app.icon className="size-5" />
              </span>
              <ChevronRight className="size-4 text-muted-foreground transition-transform group-hover:translate-x-1" />
            </div>
            <p className="mt-4 text-sm font-semibold">{t(app.labelKey)}</p>
            <p className="mt-1 text-xs text-muted-foreground">{app.value}</p>
          </button>
        ))}
      </section>

      <section className="grid gap-4 xl:grid-cols-[1.45fr_0.55fr]">
        <div className="console-panel">
          <PanelHeader icon={BookOpen} title={t("dashboard.myCourses")} action={t("dashboard.viewAll")} />
          <div className="mt-4 grid gap-3 md:grid-cols-2 xl:grid-cols-3">
            {COURSES.map((course) => (
              <div key={course.id} className="console-module-card overflow-hidden p-0">
                <div className={`flex h-20 items-center justify-between bg-gradient-to-br ${course.accent} px-4 text-white`}>
                  <BookOpen className="size-7 opacity-80" />
                  <Badge variant="secondary" className="bg-white/18 text-white">{course.progress}%</Badge>
                </div>
                <div className="p-4">
                  <p className="line-clamp-1 text-sm font-semibold">{course.title}</p>
                  <p className="mt-1 text-xs text-muted-foreground">{course.teacher}</p>
                  <div className="mt-3 flex items-center gap-2">
                    <div className="h-2 flex-1 overflow-hidden rounded-full bg-muted">
                      <div className="h-full rounded-full bg-primary" style={{ width: `${course.progress}%` }} />
                    </div>
                    <PlayCircle className="size-4 text-primary" />
                  </div>
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={Calendar} title={t("dashboard.mySchedule")} action={t("dashboard.today")} />
          <div className="mt-4 space-y-3">
            {SCHEDULE_TODAY.map((item) => (
              <div key={`${item.time}-${item.course}`} className="console-status-row flex items-start gap-3 p-3">
                <div className="mt-1 flex h-10 w-1 shrink-0 rounded-full bg-primary/45" />
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">{item.course}</p>
                  <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                    <Clock className="size-3" />
                    <span>{item.time}</span>
                    <span>{item.room}</span>
                    <Badge variant="outline" className="h-5 text-[10px]">{item.type}</Badge>
                  </div>
                </div>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="grid gap-4 xl:grid-cols-[0.9fr_1.1fr]">
        <div className="console-panel">
          <PanelHeader icon={LayoutGrid} title={t("dashboard.appCenter")} action={t("dashboard.viewAll")} />
          <div className="mt-4 grid grid-cols-2 gap-3">
            {[
              { name: "JupyterLab", desc: "在线编程", icon: FlaskConical },
              { name: "VS Code Web", desc: "代码编辑", icon: Sparkles },
              { name: "模型训练", desc: "GPU 任务", icon: Zap },
              { name: "知识库", desc: "RAG 实验", icon: Brain },
            ].map((app) => (
              <button key={app.name} className="console-status-row flex items-center gap-3 p-3 text-left">
                <span className="console-icon-tile">
                  <app.icon className="size-4" />
                </span>
                <span>
                  <span className="block text-sm font-medium">{app.name}</span>
                  <span className="block text-xs text-muted-foreground">{app.desc}</span>
                </span>
              </button>
            ))}
          </div>
        </div>

        <div className="grid gap-4 md:grid-cols-2">
          <div className="console-panel">
            <PanelHeader icon={Bell} title={t("dashboard.notifications")} action={t("dashboard.viewAll")} />
            <div className="mt-4 space-y-3">
              {NOTIFICATIONS.map((item) => (
                <div key={item.id} className="flex items-start gap-3 rounded-lg p-2 transition-colors hover:bg-muted/50">
                  <span className={`mt-1.5 size-2.5 shrink-0 rounded-full ${item.unread ? "bg-red-500" : "bg-muted-foreground/30"}`} />
                  <div className="min-w-0 flex-1">
                    <p className={`line-clamp-1 text-sm ${item.unread ? "font-medium" : "text-muted-foreground"}`}>{item.title}</p>
                    <p className="mt-1 text-xs text-muted-foreground">{item.time}</p>
                  </div>
                </div>
              ))}
            </div>
          </div>

          <div className="console-panel">
            <PanelHeader icon={FileText} title={t("dashboard.myApplications")} action={t("dashboard.viewAll")} />
            <div className="mt-4 space-y-3">
              {APPLICATIONS.map((app) => (
                <div key={app.title} className="console-status-row flex items-center gap-3 p-3">
                  <div className="min-w-0 flex-1">
                    <p className="line-clamp-1 text-sm font-medium">{app.title}</p>
                    <p className="mt-1 text-xs text-muted-foreground">{app.time}</p>
                  </div>
                  <Badge
                    variant={app.status === "approved" ? "default" : app.status === "pending" ? "secondary" : "destructive"}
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
          </div>
        </div>
      </section>
    </div>
  );
}

function PanelHeader({ icon: Icon, title, action }: { icon: typeof BookOpen; title: string; action?: string }) {
  return (
    <div className="flex items-center justify-between gap-3">
      <div className="flex items-center gap-3">
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
        <h2 className="text-base font-semibold">{title}</h2>
      </div>
      {action && (
        <button className="flex items-center gap-1 text-xs text-muted-foreground hover:text-primary">
          {action}
          <ChevronRight className="size-3" />
        </button>
      )}
    </div>
  );
}

function toneText(tone: string) {
  if (tone === "blue") return "text-sky-600";
  if (tone === "green") return "text-emerald-600";
  if (tone === "purple") return "text-violet-600";
  if (tone === "amber") return "text-amber-600";
  if (tone === "red") return "text-rose-600";
  return "text-teal-600";
}
