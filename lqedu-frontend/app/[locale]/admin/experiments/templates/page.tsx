import { setRequestLocale } from "next-intl/server";
import { FlaskConical, Plus, Eye, Edit, Copy } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminExperimentTemplatesPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <ExpTemplatesContent />;
}

const TEMPLATES = [
  { id: "ET001", name: "JupyterLab Python 实验模板", env: "JupyterLab", type: "代码实验", usageCount: 28 },
  { id: "ET002", name: "VS Code Web 实验模板", env: "VS Code", type: "代码实验", usageCount: 15 },
  { id: "ET003", name: "Prompt 调试实验模板", env: "Prompt 台", type: "AI 实验", usageCount: 8 },
  { id: "ET004", name: "RAG 构建实验模板", env: "RAG 工作台", type: "AI 实验", usageCount: 5 },
  { id: "ET005", name: "Agent 编排实验模板", env: "Agent 台", type: "AI 实验", usageCount: 3 },
];

function ExpTemplatesContent() {
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold">实验模板</h1>
          <p className="text-sm text-muted-foreground">管理实验环境模板，快速创建实验任务</p>
        </div>
        <Button className="gap-2"><Plus className="size-4" /> 新建模板</Button>
      </div>

      <div className="space-y-3">
        {TEMPLATES.map((tpl) => (
          <Card key={tpl.id} className="cursor-pointer transition-shadow hover:shadow-md">
            <CardContent className="flex items-center gap-4 p-4">
              <div className="flex size-12 items-center justify-center rounded-xl bg-teal-100 dark:bg-teal-950">
                <FlaskConical className="size-6 text-teal-600" />
              </div>
              <div className="flex-1">
                <h3 className="text-sm font-semibold">{tpl.name}</h3>
                <div className="mt-0.5 flex items-center gap-2 text-xs text-muted-foreground">
                  <Badge variant="outline" className="text-[10px]">{tpl.type}</Badge>
                  <span>环境: {tpl.env}</span>
                </div>
              </div>
              <div className="text-center">
                <p className="text-lg font-bold">{tpl.usageCount}</p>
                <p className="text-xs text-muted-foreground">已使用</p>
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
