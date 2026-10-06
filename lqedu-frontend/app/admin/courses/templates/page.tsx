
import { FileText, Plus, Eye, Edit, Copy } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";


export default async function AdminCourseTemplatesPage() {
  return <TemplatesContent />;
}

const TEMPLATES = [
  { id: "T001", nameKey: "tpl1Name", experiments: 5, chapters: 10, usageCount: 12, status: "active" },
  { id: "T002", nameKey: "tpl2Name", experiments: 6, chapters: 12, usageCount: 8, status: "active" },
  { id: "T003", nameKey: "tpl3Name", experiments: 4, chapters: 8, usageCount: 5, status: "active" },
  { id: "T004", nameKey: "tpl4Name", experiments: 3, chapters: 6, usageCount: 2, status: "draft" },
];

function TemplatesContent() {
  const t = getTranslations("Admin.courseTemplates");
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        {/* 原版即死控件；课程模板表与接口属第 5 期，先置灰，不假装能用 */}
        <Button className="gap-2" disabled title={t("disabledHint")}>
          <Plus className="size-4" /> {t("createTemplate")}
        </Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {TEMPLATES.map((tpl) => (
          <Card key={tpl.id} className="cursor-pointer transition-shadow hover:shadow-md">
            <CardContent className="p-5">
              <div className="flex items-start justify-between">
                <div className="flex size-10 items-center justify-center rounded-xl bg-amber-100 dark:bg-amber-950">
                  <FileText className="size-5 text-amber-600" />
                </div>
                <Badge variant={tpl.status === "active" ? "default" : "secondary"} className="text-[10px]">
                  {tpl.status === "active" ? t("statusActive") : t("statusDraft")}
                </Badge>
              </div>
              <h3 className="mt-3 text-sm font-semibold line-clamp-2">{t(tpl.nameKey)}</h3>
              <div className="mt-2 flex items-center gap-3 text-xs text-muted-foreground">
                <span>{t("chaptersUnit", { count: tpl.chapters })}</span>
                <span>{t("experimentsUnit", { count: tpl.experiments })}</span>
                <span>{t("usageCount", { count: tpl.usageCount })}</span>
              </div>
              <div className="mt-3 flex justify-end gap-1 border-t pt-3">
                <Button variant="ghost" size="icon" className="size-7" disabled title={t("disabledHint")}>
                  <Eye className="size-3.5" />
                </Button>
                <Button variant="ghost" size="icon" className="size-7" disabled title={t("disabledHint")}>
                  <Edit className="size-3.5" />
                </Button>
                <Button variant="ghost" size="icon" className="size-7" disabled title={t("disabledHint")}>
                  <Copy className="size-3.5" />
                </Button>
              </div>
            </CardContent>
          </Card>
        ))}
      </div>
    </div>
  );
}
