import { useTranslations } from "@/lib/static-translations";
import {
  Activity,
  AlertTriangle,
  ArrowUpRight,
  BookOpen,
  Cpu,
  Database,
  FlaskConical,
  Gauge,
  HardDrive,
  Network,
  Server,
  ShieldCheck,
  Users,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";

const METRICS = [
  { icon: Users, labelKey: "totalUsers", value: "2,847", delta: "+12.4%", tone: "blue", bars: [34, 48, 42, 64, 58, 72, 80] },
  { icon: BookOpen, labelKey: "totalCourses", value: "156", delta: "+8", tone: "green", bars: [38, 40, 55, 52, 66, 70, 76] },
  { icon: FlaskConical, labelKey: "totalExperiments", value: "432", delta: "+31", tone: "purple", bars: [28, 44, 51, 46, 61, 73, 88] },
  { icon: Activity, labelKey: "onlineUsers", value: "389", delta: "+18.2%", tone: "amber", bars: [45, 50, 66, 54, 70, 84, 78] },
] as const;

const RESOURCES = [
  { icon: Cpu, labelKey: "cpuUsage", value: "72%", progress: 72, tone: "blue" },
  { icon: HardDrive, labelKey: "memoryUsage", value: "68%", progress: 68, tone: "green" },
  { icon: Server, labelKey: "gpuUsage", value: "85%", progress: 85, tone: "amber" },
  { icon: Database, labelKey: "storageUsage", value: "2.4TB / 5TB", progress: 48, tone: "purple" },
] as const;

const ALERTS = [
  { type: "error", msg: "GPU 节点 gpu-03 离线", time: "5 分钟前" },
  { type: "warning", msg: "存储空间使用率超过 80%", time: "1 小时前" },
  { type: "warning", msg: "数据库连接池接近上限", time: "2 小时前" },
  { type: "info", msg: "自动备份已完成", time: "6 小时前" },
];

const OPERATIONS = [
  { user: "管理员", action: "创建了新课程《深度学习进阶》", time: "10 分钟前" },
  { user: "李教授", action: "发布了实验任务 CNN 图像分类", time: "30 分钟前" },
  { user: "系统", action: "自动清理了 30 个过期容器", time: "1 小时前" },
  { user: "管理员", action: "更新了 GPU 资源配额", time: "2 小时前" },
];

const SERVICES = [
  { icon: Network, name: "API Gateway", status: "healthy", uptime: "99.99%" },
  { icon: Database, name: "数据库", status: "healthy", uptime: "99.95%" },
  { icon: Gauge, name: "GPU 调度器", status: "warning", uptime: "99.80%" },
  { icon: HardDrive, name: "对象存储", status: "healthy", uptime: "99.99%" },
  { icon: ShieldCheck, name: "认证服务", status: "healthy", uptime: "99.99%" },
  { icon: Activity, name: "消息队列", status: "healthy", uptime: "99.90%" },
  { icon: Server, name: "监控服务", status: "healthy", uptime: "99.95%" },
  { icon: BookOpen, name: "日志服务", status: "healthy", uptime: "99.99%" },
];

export default async function AdminDashboardPage() {
  return <DashboardContent />;
}

function DashboardContent() {
  const t = useTranslations("Admin.dashboard");

  return (
    <div className="console-page space-y-5">
      <section className="console-hero console-hero-grid">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div className="max-w-3xl">
            <Badge variant="secondary" className="mb-3">Platform Command Center</Badge>
            <h1 className="text-2xl font-semibold tracking-tight text-foreground">平台运营控制台</h1>
            <p className="mt-2 max-w-2xl text-sm leading-6 text-muted-foreground">
              汇总用户、课程、实验、算力和安全状态，面向日常运维、资源调度和教学保障的统一视图。
            </p>
          </div>
          <div className="grid min-w-[280px] grid-cols-3 gap-2">
            {["在线 389", "告警 3", "GPU 85%"].map((item) => (
              <div key={item} className="rounded-xl border border-border/70 bg-background/50 px-3 py-2 text-center">
                <p className="text-sm font-semibold">{item.split(" ")[1]}</p>
                <p className="text-[11px] text-muted-foreground">{item.split(" ")[0]}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {METRICS.map((metric) => (
          <MetricCard key={metric.labelKey} label={t(metric.labelKey)} {...metric} />
        ))}
      </section>

      <section className="grid gap-4 xl:grid-cols-[1.15fr_0.85fr]">
        <div className="console-panel">
          <PanelHeader icon={Gauge} title="资源态势" desc="CPU、内存、GPU 和存储利用率" />
          <div className="mt-4 grid gap-3 sm:grid-cols-2">
            {RESOURCES.map((resource) => (
              <div key={resource.labelKey} className="console-status-row p-4">
                <div className="flex items-center justify-between gap-3">
                  <div className="flex items-center gap-2">
                    <span className={`console-icon-tile ${toneText(resource.tone)}`}>
                      <resource.icon className="size-4" />
                    </span>
                    <span className="text-sm font-medium">{t(resource.labelKey)}</span>
                  </div>
                  <span className="text-sm font-semibold">{resource.value}</span>
                </div>
                <div className="mt-4 h-2 overflow-hidden rounded-full bg-muted">
                  <div className={`h-full rounded-full ${toneBg(resource.tone)}`} style={{ width: `${resource.progress}%` }} />
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={AlertTriangle} title={t("systemAlerts")} desc={t("last24h")} />
          <div className="mt-4 space-y-3">
            {ALERTS.map((alert) => (
              <div key={alert.msg} className="console-status-row flex items-start gap-3 p-3">
                <span className={`mt-1.5 size-2.5 shrink-0 rounded-full ${alert.type === "error" ? "bg-red-500" : alert.type === "warning" ? "bg-amber-500" : "bg-sky-500"}`} />
                <div className="min-w-0 flex-1">
                  <p className="text-sm font-medium">{alert.msg}</p>
                  <p className="mt-0.5 text-xs text-muted-foreground">{alert.time}</p>
                </div>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="grid gap-4 xl:grid-cols-[0.9fr_1.1fr]">
        <div className="console-panel">
          <PanelHeader icon={Activity} title={t("recentOperations")} desc="最近平台变更" />
          <div className="mt-4 space-y-3">
            {OPERATIONS.map((op) => (
              <div key={`${op.user}-${op.time}`} className="console-status-row flex items-start gap-3 p-3">
                <div className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-primary/10 text-xs font-semibold text-primary">
                  {op.user[0]}
                </div>
                <div className="min-w-0 flex-1">
                  <p className="text-sm"><span className="font-medium">{op.user}</span> {op.action}</p>
                  <p className="mt-0.5 text-xs text-muted-foreground">{op.time}</p>
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={Server} title={t("serviceStatus")} desc={t("allServices")} />
          <div className="mt-4 grid gap-3 sm:grid-cols-2">
            {SERVICES.map((service) => (
              <div key={service.name} className="console-status-row flex items-center gap-3 p-3">
                <span className={`console-icon-tile ${service.status === "healthy" ? "text-emerald-600" : "text-amber-600"}`}>
                  <service.icon className="size-4" />
                </span>
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">{service.name}</p>
                  <p className="text-xs text-muted-foreground">可用性 {service.uptime}</p>
                </div>
                <span className={`size-2.5 rounded-full ${service.status === "healthy" ? "bg-emerald-500" : "bg-amber-500"}`} />
              </div>
            ))}
          </div>
        </div>
      </section>
    </div>
  );
}

function MetricCard({
  icon: Icon,
  label,
  value,
  delta,
  tone,
  bars,
}: {
  icon: typeof Users;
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
        <Sparkline bars={bars} />
      </div>
    </div>
  );
}

function Sparkline({ bars }: { bars: readonly number[] }) {
  return (
    <div className="console-sparkline w-24">
      {bars.map((height, index) => (
        <span key={`${height}-${index}`} style={{ height: `${height}%` }} />
      ))}
    </div>
  );
}

function PanelHeader({ icon: Icon, title, desc }: { icon: typeof Activity; title: string; desc: string }) {
  return (
    <div className="flex items-center justify-between gap-3">
      <div className="flex items-center gap-3">
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
        <div>
          <h2 className="text-base font-semibold">{title}</h2>
          <p className="text-xs text-muted-foreground">{desc}</p>
        </div>
      </div>
    </div>
  );
}

function toneText(tone: string) {
  return tone === "blue" ? "text-sky-600" : tone === "green" ? "text-emerald-600" : tone === "amber" ? "text-amber-600" : "text-violet-600";
}

function toneBg(tone: string) {
  return tone === "blue" ? "bg-sky-500" : tone === "green" ? "bg-emerald-500" : tone === "amber" ? "bg-amber-500" : "bg-violet-500";
}
