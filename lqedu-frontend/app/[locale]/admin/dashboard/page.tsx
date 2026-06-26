import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import {
  Users,
  BookOpen,
  FlaskConical,
  Activity,
  Cpu,
  HardDrive,
  Shield,
  TrendingUp,
  AlertTriangle,
  CheckCircle,
  Clock,
  Server,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminDashboardPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <DashboardContent />;
}

function DashboardContent() {
  const t = useTranslations("Admin.dashboard");

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      {/* 核心指标卡片 */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[
          { icon: Users, label: t("totalUsers"), value: "2,847", color: "text-blue-500", bg: "bg-blue-100 dark:bg-blue-950" },
          { icon: BookOpen, label: t("totalCourses"), value: "156", color: "text-green-500", bg: "bg-green-100 dark:bg-green-950" },
          { icon: FlaskConical, label: t("totalExperiments"), value: "432", color: "text-purple-500", bg: "bg-purple-100 dark:bg-purple-950" },
          { icon: Activity, label: t("onlineUsers"), value: "389", color: "text-orange-500", bg: "bg-orange-100 dark:bg-orange-950" },
        ].map((stat) => {
          const Icon = stat.icon;
          return (
            <Card key={stat.label}>
              <CardContent className="flex items-center gap-4 p-4">
                <div className={`flex size-12 items-center justify-center rounded-xl ${stat.bg}`}>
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

      {/* 资源监控 */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[
          { icon: Cpu, label: t("cpuUsage"), value: "72%", color: "text-blue-600", progress: 72 },
          { icon: HardDrive, label: t("memoryUsage"), value: "68%", color: "text-green-600", progress: 68 },
          { icon: Server, label: t("gpuUsage"), value: "85%", color: "text-orange-600", progress: 85 },
          { icon: HardDrive, label: t("storageUsage"), value: "2.4TB/5TB", color: "text-purple-600", progress: 48 },
        ].map((resource) => {
          const Icon = resource.icon;
          return (
            <Card key={resource.label}>
              <CardContent className="p-4">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <Icon className={`size-4 ${resource.color}`} />
                    <span className="text-sm font-medium">{resource.label}</span>
                  </div>
                  <span className="text-sm font-bold">{resource.value}</span>
                </div>
                <div className="mt-2 h-2 w-full overflow-hidden rounded-full bg-muted">
                  <div
                    className={`h-full rounded-full ${resource.color.replace("text-", "bg-")}`}
                    style={{ width: `${resource.progress}%` }}
                  />
                </div>
              </CardContent>
            </Card>
          );
        })}
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        {/* 系统告警 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <AlertTriangle className="size-4 text-red-500" />
              {t("systemAlerts")}
            </CardTitle>
            <Badge variant="secondary" className="text-[11px]">{t("last24h")}</Badge>
          </CardHeader>
          <CardContent>
            <div className="space-y-3">
              {[
                { type: "error", msg: "GPU 节点 gpu-03 离线", time: "5 分钟前" },
                { type: "warning", msg: "存储空间使用率超过 80%", time: "1 小时前" },
                { type: "warning", msg: "数据库连接池接近上限", time: "2 小时前" },
                { type: "info", msg: "自动备份已完成", time: "6 小时前" },
              ].map((alert, i) => (
                <div key={i} className="flex items-start gap-3 rounded-lg p-2 transition-colors hover:bg-accent">
                  <div className={`mt-1 size-2 shrink-0 rounded-full ${alert.type === "error" ? "bg-red-500" : alert.type === "warning" ? "bg-yellow-500" : "bg-blue-500"}`} />
                  <div className="flex-1">
                    <p className="text-sm">{alert.msg}</p>
                    <p className="text-xs text-muted-foreground">{alert.time}</p>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>

        {/* 最近操作 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Clock className="size-4 text-primary" />
              {t("recentOperations")}
            </CardTitle>
          </CardHeader>
          <CardContent>
            <div className="space-y-3">
              {[
                { user: "管理员", action: "创建了新课程《深度学习进阶》", time: "10 分钟前" },
                { user: "李教授", action: "发布了实验任务 CNN 图像分类", time: "30 分钟前" },
                { user: "系统", action: "自动清理了 30 个过期容器", time: "1 小时前" },
                { user: "管理员", action: "更新了 GPU 资源配额", time: "2 小时前" },
              ].map((op, i) => (
                <div key={i} className="flex items-start gap-3 rounded-lg p-2 transition-colors hover:bg-accent">
                  <div className="flex size-8 shrink-0 items-center justify-center rounded-full bg-muted text-xs font-medium">
                    {op.user[0]}
                  </div>
                  <div className="flex-1">
                    <p className="text-sm"><span className="font-medium">{op.user}</span> {op.action}</p>
                    <p className="text-xs text-muted-foreground">{op.time}</p>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>

      {/* 服务状态 */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Server className="size-4 text-primary" />
            {t("serviceStatus")}
          </CardTitle>
          <Badge variant="secondary" className="text-[11px]">{t("allServices")}</Badge>
        </CardHeader>
        <CardContent>
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {[
              { name: "API Gateway", status: "healthy", uptime: "99.99%" },
              { name: "数据库", status: "healthy", uptime: "99.95%" },
              { name: "GPU 调度器", status: "warning", uptime: "99.80%" },
              { name: "对象存储", status: "healthy", uptime: "99.99%" },
              { name: "认证服务", status: "healthy", uptime: "99.99%" },
              { name: "消息队列", status: "healthy", uptime: "99.90%" },
              { name: "监控服务", status: "healthy", uptime: "99.95%" },
              { name: "日志服务", status: "healthy", uptime: "99.99%" },
            ].map((service) => (
              <div key={service.name} className="flex items-center gap-3 rounded-lg border p-3">
                <div className={`size-2 shrink-0 rounded-full ${service.status === "healthy" ? "bg-green-500" : "bg-yellow-500"}`} />
                <div className="flex-1">
                  <p className="text-sm font-medium">{service.name}</p>
                  <p className="text-xs text-muted-foreground">可用性 {service.uptime}</p>
                </div>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
