"use client";

import { useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import { FileText, Plus, Calendar, Tag } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/* ── 模拟申请数据 ── */
const APPLICATIONS = [
  {
    id: "1",
    title: "GPU 资源申请 (A100 x1)",
    status: "approved",
    time: "2026-06-20",
    category: "算力资源",
  },
  {
    id: "2",
    title: "实验环境续期申请",
    status: "pending",
    time: "2026-06-22",
    category: "环境管理",
  },
  {
    id: "3",
    title: "竞赛团队组建申请",
    status: "approved",
    time: "2026-06-18",
    category: "竞赛管理",
  },
  {
    id: "4",
    title: "模型微调任务申请",
    status: "rejected",
    time: "2026-06-15",
    category: "AI 工具",
  },
  {
    id: "5",
    title: "数据集下载申请",
    status: "approved",
    time: "2026-06-10",
    category: "资源管理",
  },
  {
    id: "6",
    title: "实验室访问权限申请",
    status: "pending",
    time: "2026-06-25",
    category: "安全管理",
  },
];

type FilterKey = "all" | "pending" | "approved" | "rejected";

const STATUS_CONFIG: Record<
  string,
  { label: string; variant: "default" | "secondary" | "destructive" | "outline"; dotClass: string }
> = {
  approved: { label: "已通过", variant: "default", dotClass: "bg-green-500" },
  pending: { label: "审批中", variant: "secondary", dotClass: "bg-yellow-500" },
  rejected: { label: "已驳回", variant: "destructive", dotClass: "bg-red-500" },
};

export function ApplicationsContent() {
  const t = useTranslations("Student");
  const [activeFilter, setActiveFilter] = useState<FilterKey>("all");

  const filters: { key: FilterKey; label: string }[] = [
    { key: "all", label: "全部" },
    { key: "pending", label: "审批中" },
    { key: "approved", label: "已通过" },
    { key: "rejected", label: "已驳回" },
  ];

  const filteredApplications = APPLICATIONS.filter((app) => {
    if (activeFilter === "all") return true;
    return app.status === activeFilter;
  });

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      {/* ── 页面标题 ── */}
      <div className="flex items-center justify-between">
        <h1 className="flex items-center gap-2 text-2xl font-bold">
          <FileText className="size-6 text-primary" />
          我的申请
        </h1>
        <Button size="sm">
          <Plus className="size-4" />
          新建申请
        </Button>
      </div>

      {/* ── 筛选标签 ── */}
      <div className="flex gap-2">
        {filters.map((f) => (
          <Button
            key={f.key}
            variant={activeFilter === f.key ? "default" : "outline"}
            size="sm"
            onClick={() => setActiveFilter(f.key)}
          >
            {f.label}
          </Button>
        ))}
      </div>

      {/* ── 申请列表 ── */}
      {filteredApplications.length === 0 ? (
        <Card>
          <CardContent className="flex flex-col items-center justify-center py-16 text-muted-foreground">
            <FileText className="size-10 mb-3 opacity-40" />
            <p className="text-sm">暂无相关申请记录</p>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-3">
          {filteredApplications.map((app) => {
            const statusConf = STATUS_CONFIG[app.status];

            return (
              <Card
                key={app.id}
                className="group cursor-pointer transition-shadow hover:shadow-md"
              >
                <CardContent className="flex items-center gap-4 py-5">
                  {/* 状态指示条 */}
                  <div
                    className={cn(
                      "w-1 h-10 shrink-0 rounded-full",
                      statusConf.dotClass
                    )}
                  />

                  {/* 主体内容 */}
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-2">
                      <h3 className="text-sm font-medium truncate">
                        {app.title}
                      </h3>
                      <Badge
                        variant={statusConf.variant}
                        className="shrink-0 text-[11px]"
                      >
                        {statusConf.label}
                      </Badge>
                    </div>

                    <div className="mt-1.5 flex items-center gap-4 text-xs text-muted-foreground">
                      <span className="flex items-center gap-1">
                        <Calendar className="size-3" />
                        {app.time}
                      </span>
                      <span className="flex items-center gap-1">
                        <Tag className="size-3" />
                        {app.category}
                      </span>
                    </div>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
