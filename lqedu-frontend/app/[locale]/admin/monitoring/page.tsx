import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import { Activity, Server, Database, Wifi, AlertTriangle, CheckCircle, Clock, RefreshCw } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminMonitoringPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <MonitoringContent />;
}

const SERVICES = [
  { name: "API Gateway", status: "healthy", uptime: "99.99%", responseTime: "12ms" },
  { name: "数据库 (PostgreSQL)", status: "healthy", uptime: "99.95%", responseTime: "3ms" },
  { name: "GPU 调度器", status: "warning", uptime: "99.80%", responseTime: "45ms" },
  { name: "对象存储 (MinIO)", status: "healthy", uptime: "99.99%", responseTime: "8ms" },
  { name: "认证服务", status: "healthy", uptime: "99.99%", responseTime: "5ms" },
  { name: "消息队列 (RabbitMQ)", status: "healthy", uptime: "99.90%", responseTime: "2ms" },
  { name: "监控服务 (Prometheus)", status: "healthy", uptime: "99.95%", responseTime: "15ms" },
  { name: "日志服务 (ELK)", status: "healthy", uptime: "99.99%", responseTime: "20ms" },
];

function MonitoringContent() {
  const t = useTranslations("Admin.monitoring");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button variant="outline" className="gap-2">
          <RefreshCw className="size-4" /> {t("refresh")}
        </Button>
      </div>

      {/* 总体状态 */}
      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { icon: CheckCircle, label: t("healthyServices"), value: "7/8", color: "text-green-600" },
          { icon: AlertTriangle, label: t("warnings"), value: "1", color: "text-yellow-600" },
          { icon: Clock, label: t("avgResponseTime"), value: "13ms", color: "text-blue-600" },
          { icon: Activity, label: t("requestsPerSec"), value: "1,247", color: "text-purple-600" },
        ].map((stat) => {
          const Icon = stat.icon;
          return (
            <Card key={stat.label}>
              <CardContent className="flex items-center gap-3 p-4">
                <Icon className={`size-5 ${stat.color}`} />
                <div>
                  <p className="text-xl font-bold">{stat.value}</p>
                  <p className="text-xs text-muted-foreground">{stat.label}</p>
                </div>
              </CardContent>
            </Card>
          );
        })}
      </div>

      {/* 服务状态列表 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Server className="size-4 text-primary" />
            {t("serviceStatus")}
          </CardTitle>
        </CardHeader>
        <CardContent>
          <div className="space-y-2">
            {SERVICES.map((service) => (
              <div key={service.name} className="flex items-center gap-4 rounded-lg border p-3">
                <div className={`size-3 shrink-0 rounded-full ${service.status === "healthy" ? "bg-green-500" : "bg-yellow-500"}`} />
                <div className="flex-1">
                  <p className="text-sm font-medium">{service.name}</p>
                </div>
                <Badge variant={service.status === "healthy" ? "default" : "secondary"} className="text-[10px]">
                  {service.status === "healthy" ? t("healthy") : t("warning")}
                </Badge>
                <div className="text-right">
                  <p className="text-sm font-medium">{service.uptime}</p>
                  <p className="text-xs text-muted-foreground">{t("uptime")}</p>
                </div>
                <div className="text-right">
                  <p className="text-sm font-medium">{service.responseTime}</p>
                  <p className="text-xs text-muted-foreground">{t("responseTime")}</p>
                </div>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
