"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { Bell, CheckCheck } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/* ── 模拟通知数据 ── */
const NOTIFICATIONS = [
  {
    id: "1",
    title: "深度学习课程新增实验任务",
    time: "10分钟前",
    unread: true,
    category: "课程",
  },
  {
    id: "2",
    title: "Python 机器学习作业截止提醒",
    time: "1小时前",
    unread: true,
    category: "课程",
  },
  {
    id: "3",
    title: "系统维护通知：本周六 22:00-02:00",
    time: "3小时前",
    unread: true,
    category: "系统",
  },
  {
    id: "4",
    title: "GPU 资源申请已通过",
    time: "昨天",
    unread: true,
    category: "审批",
  },
  {
    id: "5",
    title: "大模型实训环境已分配完成",
    time: "昨天",
    unread: false,
    category: "系统",
  },
  {
    id: "6",
    title: "计算机视觉期中成绩已发布",
    time: "2天前",
    unread: false,
    category: "课程",
  },
  {
    id: "7",
    title: "实验环境续期申请已通过",
    time: "3天前",
    unread: false,
    category: "审批",
  },
  {
    id: "8",
    title: "竞赛团队组建成功",
    time: "4天前",
    unread: false,
    category: "系统",
  },
  {
    id: "9",
    title: "自然语言处理课程更新",
    time: "5天前",
    unread: false,
    category: "课程",
  },
  {
    id: "10",
    title: "模型微调任务申请被驳回",
    time: "6天前",
    unread: false,
    category: "审批",
  },
];

type FilterKey = "all" | "unread" | "课程" | "系统" | "审批";

const CATEGORY_VARIANT_MAP: Record<string, "default" | "secondary" | "destructive" | "outline"> = {
  课程: "default",
  系统: "secondary",
  审批: "outline",
};

export function NotificationsContent() {
  const t = useTranslations("Student");
  const [activeFilter, setActiveFilter] = useState<FilterKey>("all");

  const filters: { key: FilterKey; label: string }[] = [
    { key: "all", label: "全部" },
    { key: "unread", label: "未读" },
    { key: "课程", label: "课程" },
    { key: "系统", label: "系统" },
    { key: "审批", label: "审批" },
  ];

  const filteredNotifications = NOTIFICATIONS.filter((n) => {
    if (activeFilter === "all") return true;
    if (activeFilter === "unread") return n.unread;
    return n.category === activeFilter;
  });

  const unreadCount = NOTIFICATIONS.filter((n) => n.unread).length;

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      {/* ── 页面标题 ── */}
      <div className="flex items-center justify-between">
        <h1 className="flex items-center gap-2 text-2xl font-bold">
          <Bell className="size-6 text-primary" />
          消息通知
          {unreadCount > 0 && (
            <Badge variant="destructive" className="ml-1 text-xs">
              {unreadCount}
            </Badge>
          )}
        </h1>
        <Button variant="outline" size="sm">
          <CheckCheck className="size-4" />
          全部已读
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

      {/* ── 通知列表 ── */}
      <Card>
        <CardContent className="p-0">
          {filteredNotifications.length === 0 ? (
            <div className="flex flex-col items-center justify-center py-16 text-muted-foreground">
              <Bell className="size-10 mb-3 opacity-40" />
              <p className="text-sm">暂无相关通知</p>
            </div>
          ) : (
            <div className="divide-y divide-border">
              {filteredNotifications.map((n) => (
                <div
                  key={n.id}
                  className={cn(
                    "flex items-start gap-4 px-6 py-4 transition-colors hover:bg-accent/50",
                    n.unread && "bg-primary/[0.03]"
                  )}
                >
                  {/* 未读圆点 */}
                  <div className="flex h-full items-center pt-1.5">
                    <div
                      className={cn(
                        "size-2.5 shrink-0 rounded-full",
                        n.unread ? "bg-red-500" : "bg-transparent ring-1 ring-muted-foreground/20"
                      )}
                    />
                  </div>

                  {/* 内容区域 */}
                  <div className="flex-1 min-w-0">
                    <p
                      className={cn(
                        "text-sm leading-relaxed",
                        n.unread ? "font-medium text-foreground" : "text-muted-foreground"
                      )}
                    >
                      {n.title}
                    </p>
                    <p className="mt-1 text-xs text-muted-foreground">
                      {n.time}
                    </p>
                  </div>

                  {/* 分类徽章 */}
                  <Badge
                    variant={CATEGORY_VARIANT_MAP[n.category] ?? "outline"}
                    className="shrink-0 text-[11px]"
                  >
                    {n.category}
                  </Badge>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
