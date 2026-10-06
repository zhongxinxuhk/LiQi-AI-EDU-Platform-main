"use client";

import { getTranslations } from "@/lib/static-translations";
import {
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

/*
 * 应用中心（保留静态配置；按确认单 D2 本期不建 `sys_application_registry`）：
 * 8 个工具入口是平台真实存在的应用，不是编造数据；「启动」按钮对应的应用注册表
 * 未接入，一律置灰 + title 标注，绝不假装可启动。
 */
type AppItem = {
  key: string;
  name: string;
  descKey: string;
  icon: LucideIcon;
  color: string;
  bgColor: string;
  hoverBorder: string;
};

const APPS: AppItem[] = [
  {
    key: "jupyter",
    name: "JupyterLab",
    descKey: "apps.descriptions.jupyter",
    icon: Code,
    color: "text-green-600 dark:text-green-400",
    bgColor: "bg-green-50 dark:bg-green-950/40",
    hoverBorder: "hover:border-green-300 dark:hover:border-green-700",
  },
  {
    key: "vscode",
    name: "VS Code Web",
    descKey: "apps.descriptions.vscode",
    icon: FileCode,
    color: "text-blue-600 dark:text-blue-400",
    bgColor: "bg-blue-50 dark:bg-blue-950/40",
    hoverBorder: "hover:border-blue-300 dark:hover:border-blue-700",
  },
  {
    key: "terminal",
    name: "Terminal",
    descKey: "apps.descriptions.terminal",
    icon: Terminal,
    color: "text-gray-600 dark:text-gray-400",
    bgColor: "bg-gray-50 dark:bg-gray-950/40",
    hoverBorder: "hover:border-gray-300 dark:hover:border-gray-700",
  },
  {
    key: "training",
    name: "Model Training",
    descKey: "apps.descriptions.training",
    icon: Cpu,
    color: "text-purple-600 dark:text-purple-400",
    bgColor: "bg-purple-50 dark:bg-purple-950/40",
    hoverBorder: "hover:border-purple-300 dark:hover:border-purple-700",
  },
  {
    key: "dataLab",
    name: "Data Lab",
    descKey: "apps.descriptions.dataLab",
    icon: Database,
    color: "text-orange-600 dark:text-orange-400",
    bgColor: "bg-orange-50 dark:bg-orange-950/40",
    hoverBorder: "hover:border-orange-300 dark:hover:border-orange-700",
  },
  {
    key: "knowledgeBase",
    name: "Knowledge Base",
    descKey: "apps.descriptions.knowledgeBase",
    icon: BookOpen,
    color: "text-teal-600 dark:text-teal-400",
    bgColor: "bg-teal-50 dark:bg-teal-950/40",
    hoverBorder: "hover:border-teal-300 dark:hover:border-teal-700",
  },
  {
    key: "promptStudio",
    name: "Prompt Studio",
    descKey: "apps.descriptions.promptStudio",
    icon: MessageSquare,
    color: "text-indigo-600 dark:text-indigo-400",
    bgColor: "bg-indigo-50 dark:bg-indigo-950/40",
    hoverBorder: "hover:border-indigo-300 dark:hover:border-indigo-700",
  },
  {
    key: "agentBuilder",
    name: "Agent Builder",
    descKey: "apps.descriptions.agentBuilder",
    icon: GitBranch,
    color: "text-pink-600 dark:text-pink-400",
    bgColor: "bg-pink-50 dark:bg-pink-950/40",
    hoverBorder: "hover:border-pink-300 dark:hover:border-pink-700",
  },
];

export function AppsContent() {
  const t = getTranslations("Student");

  return (
    <div className="space-y-6">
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
                    {t(app.descKey)}
                  </p>
                </div>

                {/* 启动按钮 */}
                <Button
                  variant="outline"
                  size="sm"
                  className="mt-1 w-full"
                  disabled
                  title={t("apps.launchUnavailable")}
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
