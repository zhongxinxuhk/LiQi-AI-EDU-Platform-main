import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import {
  Brain,
  MessageSquare,
  Database,
  GitBranch,
  ArrowRight,
  Sparkles,
  Zap,
  BarChart3,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

type Props = { params: Promise<{ locale: string }> };

export default async function Page({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <AITrainingContent />;
}

/* ── 模拟最近会话数据 ── */
const RECENT_SESSIONS = [
  { model: "GPT-4o", topic: "机器学习作业辅导", time: "10 分钟前" },
  { model: "Claude 3.5", topic: "RAG 知识库构建实验", time: "1 小时前" },
  { model: "GPT-4o", topic: "神经网络调参指导", time: "3 小时前" },
  { model: "Qwen-Max", topic: "Agent 多步推理测试", time: "昨天 16:30" },
  { model: "DeepSeek-V3", topic: "Prompt 工程最佳实践", time: "昨天 09:15" },
];

function AITrainingContent() {
  const t = useTranslations("Student");

  const tools = [
    {
      icon: MessageSquare,
      title: t("ai.promptLab"),
      desc: t("ai.promptLabDesc"),
      badge: t("ai.badgeHot"),
      colorScheme: {
        bg: "bg-blue-50 dark:bg-blue-950/40",
        iconBg: "bg-blue-100 dark:bg-blue-900/60",
        iconColor: "text-blue-600 dark:text-blue-400",
        badgeVariant: "default" as const,
        hoverBorder: "hover:border-blue-300 dark:hover:border-blue-700",
        btnBg: "bg-blue-600 hover:bg-blue-700",
      },
    },
    {
      icon: Database,
      title: t("ai.ragWorkbench"),
      desc: t("ai.ragWorkbenchDesc"),
      badge: t("ai.badgeNew"),
      colorScheme: {
        bg: "bg-green-50 dark:bg-green-950/40",
        iconBg: "bg-green-100 dark:bg-green-900/60",
        iconColor: "text-green-600 dark:text-green-400",
        badgeVariant: "default" as const,
        hoverBorder: "hover:border-green-300 dark:hover:border-green-700",
        btnBg: "bg-green-600 hover:bg-green-700",
      },
    },
    {
      icon: GitBranch,
      title: t("ai.agentStudio"),
      desc: t("ai.agentStudioDesc"),
      badge: "Beta",
      colorScheme: {
        bg: "bg-purple-50 dark:bg-purple-950/40",
        iconBg: "bg-purple-100 dark:bg-purple-900/60",
        iconColor: "text-purple-600 dark:text-purple-400",
        badgeVariant: "secondary" as const,
        hoverBorder: "hover:border-purple-300 dark:hover:border-purple-700",
        btnBg: "bg-purple-600 hover:bg-purple-700",
      },
    },
  ];

  const stats = [
    { label: t("ai.statTotalSessions"), value: "128", icon: MessageSquare },
    { label: t("ai.statTotalTokens"), value: "2.4M", icon: Zap },
    { label: t("ai.statModelsUsed"), value: "5", icon: BarChart3 },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      {/* ── 页面标题 ── */}
      <div>
        <div className="flex items-center gap-2">
          <Brain className="size-6 text-primary" />
          <h1 className="text-2xl font-bold">{t("ai.title")}</h1>
        </div>
        <p className="mt-1 text-sm text-muted-foreground">
          {t("ai.subtitle")}
        </p>
      </div>

      {/* ── 三大工具卡片 ── */}
      <div className="grid gap-5 lg:grid-cols-3">
        {tools.map((tool) => {
          const Icon = tool.icon;
          const c = tool.colorScheme;
          return (
            <Card
              key={tool.title}
              className={cn(
                "group relative cursor-pointer transition-all duration-200",
                "hover:shadow-lg hover:-translate-y-0.5",
                c.hoverBorder
              )}
            >
              <CardContent className="p-6">
                {/* 顶部：图标 + 徽章 */}
                <div className="flex items-start justify-between">
                  <div
                    className={cn(
                      "flex size-14 items-center justify-center rounded-2xl",
                      c.iconBg
                    )}
                  >
                    <Icon className={cn("size-7", c.iconColor)} />
                  </div>
                  <Badge variant={c.badgeVariant} className="text-[10px]">
                    {tool.badge}
                  </Badge>
                </div>

                {/* 标题 + 描述 */}
                <h3 className="mt-5 text-lg font-semibold">{tool.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-muted-foreground">
                  {tool.desc}
                </p>

                {/* 进入按钮 */}
                <Button
                  size="sm"
                  className={cn(
                    "mt-5 w-full gap-1.5 text-white",
                    c.btnBg
                  )}
                >
                  {t("ai.enterTool")}
                  <ArrowRight className="size-4 transition-transform group-hover:translate-x-0.5" />
                </Button>
              </CardContent>
            </Card>
          );
        })}
      </div>

      {/* ── 下方双栏：使用统计 + 最近会话 ── */}
      <div className="grid gap-6 lg:grid-cols-2">
        {/* 使用统计 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <Sparkles className="size-4 text-primary" />
              {t("ai.usageStats")}
            </CardTitle>
            <Badge variant="secondary" className="text-[11px]">
              {t("ai.thisMonth")}
            </Badge>
          </CardHeader>
          <CardContent>
            <div className="space-y-4">
              {stats.map((stat) => {
                const StatIcon = stat.icon;
                return (
                  <div
                    key={stat.label}
                    className="flex items-center gap-4 rounded-xl border p-4 transition-colors hover:bg-accent"
                  >
                    <div className="flex size-10 items-center justify-center rounded-lg bg-primary/10">
                      <StatIcon className="size-5 text-primary" />
                    </div>
                    <div className="flex-1">
                      <p className="text-sm text-muted-foreground">
                        {stat.label}
                      </p>
                      <p className="text-2xl font-bold">{stat.value}</p>
                    </div>
                  </div>
                );
              })}
            </div>
          </CardContent>
        </Card>

        {/* 最近会话 */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <MessageSquare className="size-4 text-primary" />
              {t("ai.recentSessions")}
            </CardTitle>
            <span className="flex items-center gap-1 text-xs text-muted-foreground cursor-pointer hover:text-primary">
              {t("ai.viewAll")}
              <ArrowRight className="size-3" />
            </span>
          </CardHeader>
          <CardContent>
            <div className="space-y-1">
              {RECENT_SESSIONS.map((session, i) => (
                <div
                  key={i}
                  className="flex items-center gap-3 rounded-lg p-3 transition-colors hover:bg-accent"
                >
                  <div className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-muted text-xs font-bold text-muted-foreground">
                    {session.model.split("-")[0][0]}
                  </div>
                  <div className="flex-1 min-w-0">
                    <p className="text-sm font-medium truncate">
                      {session.topic}
                    </p>
                    <div className="mt-0.5 flex items-center gap-2 text-xs text-muted-foreground">
                      <Badge
                        variant="outline"
                        className="text-[10px] px-1.5 py-0 font-normal"
                      >
                        {session.model}
                      </Badge>
                      <span>{session.time}</span>
                    </div>
                  </div>
                  <ArrowRight className="size-4 shrink-0 text-muted-foreground/50" />
                </div>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
