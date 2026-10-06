import { getTranslations } from "@/lib/static-translations";
import { Cpu, Server, Activity, RefreshCw, Settings, Zap } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";


export default async function AdminComputePage() {
  return <ComputeContent />;
}

const GPU_NODES = [
  { id: "gpu-01", name: "NVIDIA A100 x4", nameKey: "", status: "online", gpuUsage: 85, memUsage: 72, tasks: 12 },
  { id: "gpu-02", name: "NVIDIA A100 x4", nameKey: "", status: "online", gpuUsage: 62, memUsage: 58, tasks: 8 },
  { id: "gpu-03", name: "NVIDIA V100 x8", nameKey: "", status: "offline", gpuUsage: 0, memUsage: 0, tasks: 0 },
  { id: "gpu-04", nameKey: "nodeAscendName", status: "online", gpuUsage: 45, memUsage: 38, tasks: 5 },
];

function ComputeContent() {
  const t = getTranslations("Admin.compute");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        {/* 原版即死控件；算力数据依赖外部算力平台接入（C 类，见第 7 期），先置灰 */}
        <Button variant="outline" className="gap-2" disabled title={t("refreshDisabledTitle")}>
          <RefreshCw className="size-4" /> {t("refresh")}
        </Button>
      </div>

      {/* 资源概览 */}
      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { icon: Cpu, label: t("totalGpus"), value: "20", color: "text-blue-600" },
          { icon: Server, label: t("onlineNodes"), value: "3/4", color: "text-green-600" },
          { icon: Activity, label: t("avgUtilization"), value: "64%", color: "text-orange-600" },
          { icon: Zap, label: t("pendingTasks"), value: "7", color: "text-purple-600" },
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

      {/* GPU 节点列表 */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("gpuNodes")}</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="space-y-3">
            {GPU_NODES.map((node) => (
              <div key={node.id} className="flex items-center gap-4 rounded-lg border p-4">
                <div className={`size-3 shrink-0 rounded-full ${node.status === "online" ? "bg-green-500" : "bg-red-500"}`} />
                <div className="flex-1">
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-medium">{node.id}</span>
                    <span className="text-xs text-muted-foreground">{node.nameKey ? t(node.nameKey) : node.name}</span>
                    <Badge variant={node.status === "online" ? "default" : "destructive"} className="text-[10px]">
                      {node.status === "online" ? t("online") : t("offline")}
                    </Badge>
                  </div>
                  {node.status === "online" && (
                    <div className="mt-2 flex gap-4">
                      <div className="flex-1">
                        <div className="flex items-center justify-between text-xs">
                          <span>GPU</span>
                          <span>{node.gpuUsage}%</span>
                        </div>
                        <div className="mt-1 h-2 w-full overflow-hidden rounded-full bg-muted">
                          <div className={`h-full rounded-full ${node.gpuUsage > 80 ? "bg-red-500" : "bg-blue-500"}`} style={{ width: `${node.gpuUsage}%` }} />
                        </div>
                      </div>
                      <div className="flex-1">
                        <div className="flex items-center justify-between text-xs">
                          <span>{t("memory")}</span>
                          <span>{node.memUsage}%</span>
                        </div>
                        <div className="mt-1 h-2 w-full overflow-hidden rounded-full bg-muted">
                          <div className={`h-full rounded-full ${node.memUsage > 80 ? "bg-red-500" : "bg-green-500"}`} style={{ width: `${node.memUsage}%` }} />
                        </div>
                      </div>
                      <div className="text-center">
                        <p className="text-lg font-bold">{node.tasks}</p>
                        <p className="text-xs text-muted-foreground">{t("tasks")}</p>
                      </div>
                    </div>
                  )}
                </div>
                <Button variant="ghost" size="icon" className="size-8" disabled title={t("settingsDisabledTitle")}>
                  <Settings className="size-4" />
                </Button>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
