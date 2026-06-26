import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import {
  FlaskConical,
  Plus,
  Search,
  Clock,
  CheckCircle,
  XCircle,
  MoreHorizontal,
  Eye,
  Edit,
  Copy,
  Trash2,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Props = { params: Promise<{ locale: string }> };

export default async function TeacherExperimentsPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <ExperimentsContent />;
}

const EXPERIMENTS = [
  { id: "1", title: "CNN 图像分类实验", course: "深度学习原理与实践", type: "代码实验", env: "JupyterLab", submissions: 42, avgScore: 78, status: "active" },
  { id: "2", title: "RNN 文本生成实验", course: "深度学习原理与实践", type: "代码实验", env: "JupyterLab", submissions: 38, avgScore: 72, status: "active" },
  { id: "3", title: "线性回归实战", course: "Python 机器学习", type: "代码实验", env: "VS Code", submissions: 56, avgScore: 85, status: "active" },
  { id: "4", title: "Prompt 工程实训", course: "大模型应用开发", type: "AI 实验", env: "Prompt 台", submissions: 28, avgScore: 82, status: "active" },
  { id: "5", title: "RAG 知识库构建", course: "大模型应用开发", type: "AI 实验", env: "RAG 工作台", submissions: 0, avgScore: 0, status: "draft" },
  { id: "6", title: "Agent 编排实训", course: "AI Agent 工程实训", type: "AI 实验", env: "Agent 台", submissions: 0, avgScore: 0, status: "draft" },
];

function ExperimentsContent() {
  const t = useTranslations("Teacher.experiments");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2">
          <Plus className="size-4" />
          {t("createExperiment")}
        </Button>
      </div>

      <div className="flex gap-3">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder={t("searchPlaceholder")} className="h-9 pl-9" />
        </div>
        <Button variant="outline" size="sm">{t("filter.all")}</Button>
        <Button variant="ghost" size="sm">{t("filter.active")}</Button>
        <Button variant="ghost" size="sm">{t("filter.draft")}</Button>
      </div>

      <div className="space-y-3">
        {EXPERIMENTS.map((exp) => (
          <Card key={exp.id} className="cursor-pointer transition-shadow hover:shadow-md">
            <CardContent className="flex items-center gap-4 p-4">
              <div className="flex size-12 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950">
                <FlaskConical className="size-6 text-green-600 dark:text-green-400" />
              </div>
              <div className="flex-1">
                <div className="flex items-center gap-2">
                  <h3 className="text-sm font-semibold">{exp.title}</h3>
                  <Badge variant={exp.status === "active" ? "default" : "secondary"} className="text-[10px]">
                    {exp.status === "active" ? t("status.active") : t("status.draft")}
                  </Badge>
                </div>
                <p className="mt-0.5 text-xs text-muted-foreground">{exp.course} · {exp.type} · {exp.env}</p>
              </div>
              <div className="flex items-center gap-6 text-center">
                <div>
                  <p className="text-lg font-bold">{exp.submissions}</p>
                  <p className="text-xs text-muted-foreground">{t("submissions")}</p>
                </div>
                <div>
                  <p className="text-lg font-bold">{exp.avgScore || "-"}</p>
                  <p className="text-xs text-muted-foreground">{t("avgScore")}</p>
                </div>
              </div>
              <div className="flex gap-1">
                <Button variant="ghost" size="icon" className="size-8"><Eye className="size-4" /></Button>
                <Button variant="ghost" size="icon" className="size-8"><Edit className="size-4" /></Button>
                <Button variant="ghost" size="icon" className="size-8"><Copy className="size-4" /></Button>
              </div>
            </CardContent>
          </Card>
        ))}
      </div>
    </div>
  );
}
