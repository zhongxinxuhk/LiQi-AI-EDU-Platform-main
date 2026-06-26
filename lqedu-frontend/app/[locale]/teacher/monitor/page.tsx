import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import {
  Monitor as MonitorIcon,
  Users,
  Wifi,
  WifiOff,
  AlertTriangle,
  Clock,
  Activity,
  RefreshCw,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Separator } from "@/components/ui/separator";

type Props = { params: Promise<{ locale: string }> };

export default async function TeacherMonitorPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <MonitorContent />;
}

function MonitorContent() {
  const t = useTranslations("Teacher.monitor");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button variant="outline" className="gap-2">
          <RefreshCw className="size-4" />
          {t("refresh")}
        </Button>
      </div>

      {/* 实时统计 */}
      <div className="grid gap-4 sm:grid-cols-4">
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <div className="flex size-10 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950">
              <Wifi className="size-5 text-green-600" />
            </div>
            <div>
              <p className="text-xl font-bold">128</p>
              <p className="text-xs text-muted-foreground">{t("online")}</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <div className="flex size-10 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
              <Activity className="size-5 text-blue-600" />
            </div>
            <div>
              <p className="text-xl font-bold">45</p>
              <p className="text-xs text-muted-foreground">{t("activeExperiments")}</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <div className="flex size-10 items-center justify-center rounded-xl bg-orange-100 dark:bg-orange-950">
              <Clock className="size-5 text-orange-600" />
            </div>
            <div>
              <p className="text-xl font-bold">12</p>
              <p className="text-xs text-muted-foreground">{t("pendingStart")}</p>
            </div>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center gap-3 p-4">
            <div className="flex size-10 items-center justify-center rounded-xl bg-red-100 dark:bg-red-950">
              <AlertTriangle className="size-5 text-red-600" />
            </div>
            <div>
              <p className="text-xl font-bold">3</p>
              <p className="text-xs text-muted-foreground">{t("errors")}</p>
            </div>
          </CardContent>
        </Card>
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        {/* 在线学生 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Users className="size-4 text-primary" />
              {t("onlineStudents")}
            </CardTitle>
            <Badge variant="secondary" className="text-[11px]">{t("realtime")}</Badge>
          </CardHeader>
          <CardContent>
            <div className="space-y-2">
              {[
                { name: "张明远", id: "2024010001", experiment: "CNN 图像分类", duration: "45min", status: "running" },
                { name: "李小红", id: "2024010015", experiment: "线性回归实战", duration: "30min", status: "running" },
                { name: "王建国", id: "2024010023", experiment: "Prompt 工程", duration: "1h 20min", status: "running" },
                { name: "赵思远", id: "2024010045", experiment: "RAG 知识库", duration: "15min", status: "starting" },
                { name: "刘雨欣", id: "2024010067", experiment: "CNN 图像分类", duration: "55min", status: "running" },
              ].map((student, i) => (
                <div key={i} className="flex items-center gap-3 rounded-lg p-2 transition-colors hover:bg-accent">
                  <div className={`size-2 shrink-0 rounded-full ${student.status === "running" ? "bg-green-500" : "bg-yellow-500 animate-pulse"}`} />
                  <div className="flex-1">
                    <p className="text-sm font-medium">{student.name} <span className="text-xs text-muted-foreground">({student.id})</span></p>
                    <p className="text-xs text-muted-foreground">{student.experiment}</p>
                  </div>
                  <span className="text-xs text-muted-foreground">{student.duration}</span>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>

        {/* 异常告警 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <AlertTriangle className="size-4 text-red-500" />
              {t("alerts")}
            </CardTitle>
          </CardHeader>
          <CardContent>
            <div className="space-y-2">
              {[
                { type: "error", msg: "容器 OOMKilled: 2024010089 的实验环境内存溢出", time: "2 分钟前" },
                { type: "warning", msg: "GPU 资源紧张: 当前 A100 利用率 95%", time: "5 分钟前" },
                { type: "warning", msg: "实验超时: 2024010034 的 JupyterLab 已运行超过 3 小时", time: "10 分钟前" },
                { type: "info", msg: "批量提交: 深度学习课程收到 15 份同时提交", time: "20 分钟前" },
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
      </div>

      {/* 学情分析入口 */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Activity className="size-4 text-primary" />
            {t("analytics")}
          </CardTitle>
          <Button variant="ghost" size="sm">{t("viewDetails")}</Button>
        </CardHeader>
        <CardContent>
          <div className="grid gap-4 sm:grid-cols-3">
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold text-green-600">87%</p>
              <p className="text-xs text-muted-foreground">{t("completionRate")}</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold text-blue-600">76.5</p>
              <p className="text-xs text-muted-foreground">{t("avgScore")}</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold text-purple-600">4.2h</p>
              <p className="text-xs text-muted-foreground">{t("avgStudyTime")}</p>
            </div>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
