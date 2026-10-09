import { useTranslations } from "@/lib/static-translations";
import {
  Activity,
  AlertTriangle,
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

const METRICS = [
  { icon: Users, labelKey: "totalUsers", value: "2,847", delta: "+12.4%", tone: "blue" },
  { icon: BookOpen, labelKey: "totalCourses", value: "156", delta: "+8", tone: "green" },
  { icon: FlaskConical, labelKey: "totalExperiments", value: "432", delta: "+31", tone: "blue" },
  { icon: Activity, labelKey: "onlineUsers", value: "389", delta: "+18.2%", tone: "blue" },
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
      <section className="lq-page-head">
        <h1 className="lq-page-title">平台运营总览</h1>
        <p className="lq-page-desc">
          汇总用户、课程、实验、算力与安全状态 · 数据更新于 2026-10-09 23:30
        </p>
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
              <div key={resource.labelKey} className="lq-meter p-4">
                <div className="lq-meter-head">
                  <div className="flex items-center gap-2">
                    <span className="console-icon-tile">
                      <resource.icon className="size-4" />
                    </span>
                    <span className="text-sm font-medium">{t(resource.labelKey)}</span>
                  </div>
                  <span className="lq-meter-value">{resource.value}</span>
                </div>
                <div className="lq-meter-track mt-3">
                  <div
                    className="lq-meter-fill"
                    data-tone={resource.tone === "amber" ? "warn" : undefined}
                    style={{ width: `${resource.progress}%` }}
                  />
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={AlertTriangle} title={t("systemAlerts")} desc={t("last24h")} />
          <div className="mt-1">
            {ALERTS.map((alert) => (
              <div key={alert.msg} className="lq-row items-start">
                <span
                  className="lq-status-dot mt-1.5"
                  style={{
                    background:
                      alert.type === "error"
                        ? "var(--lq-danger-dot)"
                        : alert.type === "warning"
                          ? "var(--lq-warning-dot)"
                          : "var(--lq-info-dot)",
                  }}
                />
                <div className="min-w-0 flex-1">
                  <p className="lq-row-title">{alert.msg}</p>
                  <p className="lq-row-meta">{alert.time}</p>
                </div>
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="grid gap-4 xl:grid-cols-[0.9fr_1.1fr]">
        <div className="console-panel">
          <PanelHeader icon={Activity} title={t("recentOperations")} desc="最近平台变更" />
          <div className="mt-1">
            {OPERATIONS.map((op) => (
              <div key={`${op.user}-${op.time}`} className="lq-row items-start">
                <div className="flex size-8 shrink-0 items-center justify-center rounded-full bg-surface-hover text-xs font-semibold text-text-secondary">
                  {op.user[0]}
                </div>
                <div className="min-w-0 flex-1">
                  <p className="text-sm">
                    <span className="font-medium">{op.user}</span> {op.action}
                  </p>
                  <p className="lq-row-meta">{op.time}</p>
                </div>
              </div>
            ))}
          </div>
        </div>

        <div className="console-panel">
          <PanelHeader icon={Server} title={t("serviceStatus")} desc={t("allServices")} />
          <table className="lq-table mt-3">
            <thead>
              <tr>
                <th>服务</th>
                <th>状态</th>
                <th className="lq-num">可用性</th>
              </tr>
            </thead>
            <tbody>
              {SERVICES.map((service) => (
                <tr key={service.name}>
                  <td className="font-medium text-text-primary">{service.name}</td>
                  <td>
                    <span
                      className="lq-status"
                      data-tone={service.status === "healthy" ? "ok" : "warn"}
                    >
                      <span className="lq-status-dot" />
                      {service.status === "healthy" ? "正常" : "降级"}
                    </span>
                  </td>
                  <td className="lq-num">{service.uptime}</td>
                </tr>
              ))}
            </tbody>
          </table>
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
}: {
  icon: typeof Users;
  label: string;
  value: string;
  delta: string;
  tone: "blue" | "green" | "purple" | "amber";
}) {
  return (
    <div className="lq-kpi">
      <div className="flex items-center justify-between gap-3">
        <span className="text-sm text-text-tertiary">{label}</span>
        <span className="console-icon-tile">
          <Icon className="size-4" />
        </span>
      </div>
      <div className="lq-kpi-row">
        <span className="lq-kpi-value">{value}</span>
        <span
          className="lq-kpi-delta"
          data-tone={tone === "amber" ? "warn" : "up"}
        >
          {delta.startsWith("+") ? `↑ ${delta.slice(1)}` : delta}
        </span>
      </div>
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
          <h2 className="lq-section-title">{title}</h2>
          <p className="mt-0.5 text-xs text-muted-foreground">{desc}</p>
        </div>
      </div>
    </div>
  );
}
