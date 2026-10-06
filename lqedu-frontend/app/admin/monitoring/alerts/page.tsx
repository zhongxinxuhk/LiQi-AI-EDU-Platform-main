import { Search, Filter, Bell, BellOff, CheckCircle } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";


export default async function AdminAlertsPage() {
  return <AlertsContent />;
}

const ALERTS = [
  { id: "A001", severity: "critical", title: "GPU 节点 gpu-03 离线", source: "GPU 调度器", time: "5 分钟前", status: "active" },
  { id: "A002", severity: "warning", title: "存储空间使用率超过 80%", source: "存储监控", time: "1 小时前", status: "active" },
  { id: "A003", severity: "warning", title: "数据库连接池接近上限", source: "数据库监控", time: "2 小时前", status: "acknowledged" },
  { id: "A004", severity: "info", title: "自动备份已完成", source: "备份服务", time: "6 小时前", status: "resolved" },
  { id: "A005", severity: "critical", title: "API Gateway 响应时间超过 500ms", source: "网关监控", time: "昨天 22:15", status: "resolved" },
];

function AlertsContent() {
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">告警中心</h1>
          <p className="text-sm text-muted-foreground">查看和管理平台所有告警事件</p>
        </div>
        <div className="flex gap-2">
          {/* 原版即死控件；告警中心表与接口属第 5 期，先置灰，不假装能配置 */}
          <Button variant="outline" className="gap-2" disabled title="告警中心将在第 5 期接入，暂不可用">
            <BellOff className="size-4" /> 静默规则
          </Button>
          <Button variant="outline" className="gap-2" disabled title="告警中心将在第 5 期接入，暂不可用">
            <Bell className="size-4" /> 通知策略
          </Button>
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: "严重", value: "2", color: "text-red-600", bg: "bg-red-100 dark:bg-red-950" },
          { label: "警告", value: "2", color: "text-yellow-600", bg: "bg-yellow-100 dark:bg-yellow-950" },
          { label: "信息", value: "1", color: "text-blue-600", bg: "bg-blue-100 dark:bg-blue-950" },
          { label: "已解决", value: "2", color: "text-green-600", bg: "bg-green-100 dark:bg-green-950" },
        ].map((stat) => (
          <Card key={stat.label}>
            <CardContent className={`p-4 text-center ${stat.bg} rounded-xl`}>
              <p className={`text-2xl font-bold ${stat.color}`}>{stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="text-base">告警列表</CardTitle>
          <div className="flex gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input
                placeholder="搜索告警..."
                className="h-8 w-48 pl-8 text-xs"
                disabled
                title="告警中心将在第 5 期接入，搜索暂不可用"
              />
            </div>
            <Button variant="outline" size="sm" className="gap-1" disabled title="告警中心将在第 5 期接入，暂不可用">
              <Filter className="size-3" /> 筛选
            </Button>
          </div>
        </CardHeader>
        <CardContent>
          <div className="space-y-2">
            {ALERTS.map((alert) => (
              <div key={alert.id} className="flex items-center gap-4 rounded-lg border p-3">
                <div className={`size-3 shrink-0 rounded-full ${alert.severity === "critical" ? "bg-red-500" : alert.severity === "warning" ? "bg-yellow-500" : "bg-blue-500"}`} />
                <div className="flex-1">
                  <p className="text-sm font-medium">{alert.title}</p>
                  <p className="text-xs text-muted-foreground">{alert.source} · {alert.time}</p>
                </div>
                <Badge variant={alert.status === "active" ? "destructive" : alert.status === "acknowledged" ? "secondary" : "outline"} className="text-[10px]">
                  {alert.status === "active" ? "活跃" : alert.status === "acknowledged" ? "已确认" : "已解决"}
                </Badge>
                {alert.status === "active" && (
                  <Button variant="ghost" size="sm" className="gap-1 text-xs" disabled title="告警确认将在第 5 期接入，暂不可用">
                    <CheckCircle className="size-3.5" /> 确认
                  </Button>
                )}
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
