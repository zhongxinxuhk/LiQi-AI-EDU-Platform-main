import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import {
  Brain,
  Sparkles,
  FileText,
  BookOpen,
  Wand2,
  MessageSquare,
  BarChart3,
  Lightbulb,
  ArrowRight,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

type Props = { params: Promise<{ locale: string }> };

export default async function TeacherAIToolsPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <AIToolsContent />;
}

function AIToolsContent() {
  const t = useTranslations("Teacher.aiTools");

  const tools = [
    {
      icon: Wand2,
      title: t("smartGrading"),
      desc: t("smartGradingDesc"),
      badge: t("badgePopular"),
      color: "bg-blue-100 dark:bg-blue-950",
      iconColor: "text-blue-600 dark:text-blue-400",
    },
    {
      icon: BookOpen,
      title: t("courseDesign"),
      desc: t("courseDesignDesc"),
      badge: t("badgeNew"),
      color: "bg-purple-100 dark:bg-purple-950",
      iconColor: "text-purple-600 dark:text-purple-400",
    },
    {
      icon: FileText,
      title: t("examGeneration"),
      desc: t("examGenerationDesc"),
      badge: null,
      color: "bg-green-100 dark:bg-green-950",
      iconColor: "text-green-600 dark:text-green-400",
    },
    {
      icon: BarChart3,
      title: t("learningAnalytics"),
      desc: t("learningAnalyticsDesc"),
      badge: null,
      color: "bg-orange-100 dark:bg-orange-950",
      iconColor: "text-orange-600 dark:text-orange-400",
    },
    {
      icon: MessageSquare,
      title: t("teachingAssistant"),
      desc: t("teachingAssistantDesc"),
      badge: t("badgeBeta"),
      color: "bg-teal-100 dark:bg-teal-950",
      iconColor: "text-teal-600 dark:text-teal-400",
    },
    {
      icon: Lightbulb,
      title: t("knowledgeGraph"),
      desc: t("knowledgeGraphDesc"),
      badge: null,
      color: "bg-yellow-100 dark:bg-yellow-950",
      iconColor: "text-yellow-600 dark:text-yellow-400",
    },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t("title")}</h1>
        <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
      </div>

      {/* AI 工具卡片 */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {tools.map((tool) => {
          const Icon = tool.icon;
          return (
            <Card key={tool.title} className="group cursor-pointer transition-shadow hover:shadow-md">
              <CardContent className="p-5">
                <div className="flex items-start justify-between">
                  <div className={`flex size-12 items-center justify-center rounded-xl ${tool.color}`}>
                    <Icon className={`size-6 ${tool.iconColor}`} />
                  </div>
                  {tool.badge && (
                    <Badge variant="secondary" className="text-[10px]">{tool.badge}</Badge>
                  )}
                </div>
                <h3 className="mt-4 text-sm font-semibold">{tool.title}</h3>
                <p className="mt-1 text-xs leading-relaxed text-muted-foreground">{tool.desc}</p>
                <Button variant="ghost" size="sm" className="mt-3 gap-1 px-0 text-xs">
                  {t("startUsing")} <ArrowRight className="size-3" />
                </Button>
              </CardContent>
            </Card>
          );
        })}
      </div>

      {/* 使用统计 */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="flex items-center gap-2 text-base">
            <Sparkles className="size-4 text-primary" />
            {t("usageStats")}
          </CardTitle>
          <Badge variant="secondary" className="text-[11px]">{t("thisMonth")}</Badge>
        </CardHeader>
        <CardContent>
          <div className="grid gap-4 sm:grid-cols-4">
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold">156</p>
              <p className="text-xs text-muted-foreground">{t("smartGradings")}</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold">23</p>
              <p className="text-xs text-muted-foreground">{t("coursesDesigned")}</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold">45</p>
              <p className="text-xs text-muted-foreground">{t("examsGenerated")}</p>
            </div>
            <div className="rounded-xl border p-4 text-center">
              <p className="text-2xl font-bold">89%</p>
              <p className="text-xs text-muted-foreground">{t("satisfaction")}</p>
            </div>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
