import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import { FlaskConical, Search, Plus, Eye, Edit, Copy, Users, BarChart3 } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminExperimentsPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <ExperimentsContent />;
}

const EXPERIMENTS = [
  { id: "E001", title: "CNN 图像分类实验", course: "深度学习原理与实践", teacher: "王教授", submissions: 42, avgScore: 78, status: "active" },
  { id: "E002", title: "线性回归实战", course: "Python 机器学习", teacher: "李教授", submissions: 56, avgScore: 85, status: "active" },
  { id: "E003", title: "Prompt 工程实训", course: "大模型应用开发", teacher: "张教授", submissions: 28, avgScore: 82, status: "active" },
  { id: "E004", title: "RAG 知识库构建", course: "大模型应用开发", teacher: "张教授", submissions: 0, avgScore: 0, status: "draft" },
];

function ExperimentsContent() {
  const t = useTranslations("Admin.experiments");

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2">
          <Plus className="size-4" /> {t("createExperiment")}
        </Button>
      </div>

      <div className="flex gap-3">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder={t("searchPlaceholder")} className="h-9 pl-9" />
        </div>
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
                    {exp.status === "active" ? t("statusActive") : t("statusDraft")}
                  </Badge>
                </div>
                <p className="mt-0.5 text-xs text-muted-foreground">{exp.course} · {t("teacher")}: {exp.teacher}</p>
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
