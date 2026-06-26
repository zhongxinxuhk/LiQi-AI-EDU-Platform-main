"use client";

import { useTranslations } from "next-intl";
import {
  LayoutGrid,
  Code,
  FileCode,
  Terminal,
  Cpu,
  Database,
  BookOpen,
  MessageSquare,
  GitBranch,
  type LucideIcon,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/* ── 应用数据 ── */
type AppItem = {
  name: string;
  description: string;
  icon: LucideIcon;
  color: string;
  bgColor: string;
  hoverBorder: string;
};

const APPS: AppItem[] = [
  {
    name: "JupyterLab",
    description: "在线编程环境",
    icon: Code,
    color: "text-green-600 dark:text-green-400",
    bgColor: "bg-green-50 dark:bg-green-950/40",
    hoverBorder: "hover:border-green-300 dark:hover:border-green-700",
  },
  {
    name: "VS Code Web",
    description: "代码编辑器",
    icon: FileCode,
    color: "text-blue-600 dark:text-blue-400",
    bgColor: "bg-blue-50 dark:bg-blue-950/40",
    hoverBorder: "hover:border-blue-300 dark:hover:border-blue-700",
  },
  {
    name: "Terminal",
    description: "命令行终端",
    icon: Terminal,
    color: "text-gray-600 dark:text-gray-400",
    bgColor: "bg-gray-50 dark:bg-gray-950/40",
    hoverBorder: "hover:border-gray-300 dark:hover:border-gray-700",
  },
  {
    name: "Model Training",
    description: "模型训练平台",
    icon: Cpu,
    color: "text-purple-600 dark:text-purple-400",
    bgColor: "bg-purple-50 dark:bg-purple-950/40",
    hoverBorder: "hover:border-purple-300 dark:hover:border-purple-700",
  },
  {
    name: "Data Lab",
    description: "数据分析工具",
    icon: Database,
    color: "text-orange-600 dark:text-orange-400",
    bgColor: "bg-orange-50 dark:bg-orange-950/40",
    hoverBorder: "hover:border-orange-300 dark:hover:border-orange-700",
  },
  {
    name: "Knowledge Base",
    description: "RAG 知识库",
    icon: BookOpen,
    color: "text-teal-600 dark:text-teal-400",
    bgColor: "bg-teal-50 dark:bg-teal-950/40",
    hoverBorder: "hover:border-teal-300 dark:hover:border-teal-700",
  },
  {
    name: "Prompt Studio",
    description: "Prompt 调试台",
    icon: MessageSquare,
    color: "text-indigo-600 dark:text-indigo-400",
    bgColor: "bg-indigo-50 dark:bg-indigo-950/40",
    hoverBorder: "hover:border-indigo-300 dark:hover:border-indigo-700",
  },
  {
    name: "Agent Builder",
    description: "Agent 编排台",
    icon: GitBranch,
    color: "text-pink-600 dark:text-pink-400",
    bgColor: "bg-pink-50 dark:bg-pink-950/40",
    hoverBorder: "hover:border-pink-300 dark:hover:border-pink-700",
  },
];

export function AppsContent() {
  const t = useTranslations("Student");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* ── 页头 ── */}
      <div className="flex items-center gap-3">
        <div className="flex size-10 items-center justify-center rounded-xl bg-primary/10">
          <LayoutGrid className="size-5 text-primary" />
        </div>
        <div>
          <h1 className="text-xl font-semibold tracking-tight">{t("apps.title")}</h1>
          <p className="text-sm text-muted-foreground">
            {t("apps.subtitle")}
          </p>
        </div>
      </div>

      {/* ── 应用网格 ── */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {APPS.map((app) => {
          const Icon = app.icon;
          return (
            <Card
              key={app.name}
              className={cn(
                "group cursor-pointer transition-all hover:shadow-md",
                app.hoverBorder
              )}
            >
              <CardContent className="flex flex-col items-center gap-4 py-8 text-center">
                {/* 图标 */}
                <div
                  className={cn(
                    "flex size-14 items-center justify-center rounded-2xl transition-transform group-hover:scale-110",
                    app.bgColor
                  )}
                >
                  <Icon className={cn("size-7", app.color)} />
                </div>

                {/* 名称 + 描述 */}
                <div>
                  <p className="text-sm font-semibold">{app.name}</p>
                  <p className="mt-1 text-xs text-muted-foreground">
                    {app.description}
                  </p>
                </div>

                {/* 启动按钮 */}
                <Button
                  variant="outline"
                  size="sm"
                  className="mt-1 w-full"
                >
                  {t("apps.launch")}
                </Button>
              </CardContent>
            </Card>
          );
        })}
      </div>
    </div>
  );
}
