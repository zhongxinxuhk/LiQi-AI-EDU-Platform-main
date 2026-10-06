
import { FileText, Plus, Eye, Edit, Copy } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";


export default async function AdminCourseTemplatesPage() {
  return <TemplatesContent />;
}

const TEMPLATES = [
  { id: "T001", name: "Python 机器学习标准课程模板", experiments: 5, chapters: 10, usageCount: 12, status: "active" },
  { id: "T002", name: "深度学习基础课程模板", experiments: 6, chapters: 12, usageCount: 8, status: "active" },
  { id: "T003", name: "大模型应用开发课程模板", experiments: 4, chapters: 8, usageCount: 5, status: "active" },
  { id: "T004", name: "AI Agent 工程实训模板", experiments: 3, chapters: 6, usageCount: 2, status: "draft" },
];

function TemplatesContent() {
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold">课程模板</h1>
          <p className="text-sm text-muted-foreground">管理课程标准模板，快速创建新课程</p>
        </div>
        {/* 原版即死控件；课程模板表与接口属第 5 期，先置灰，不假装能用 */}
        <Button className="gap-2" disabled title="课程模板将在第 5 期接入，暂不可用">
          <Plus className="size-4" /> 新建模板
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
                  {tpl.status === "active" ? "启用" : "草稿"}
                </Badge>
              </div>
              <h3 className="mt-3 text-sm font-semibold line-clamp-2">{tpl.name}</h3>
              <div className="mt-2 flex items-center gap-3 text-xs text-muted-foreground">
                <span>{tpl.chapters} 章</span>
                <span>{tpl.experiments} 实验</span>
                <span>已使用 {tpl.usageCount} 次</span>
              </div>
              <div className="mt-3 flex justify-end gap-1 border-t pt-3">
                <Button variant="ghost" size="icon" className="size-7" disabled title="课程模板将在第 5 期接入，暂不可用">
                  <Eye className="size-3.5" />
                </Button>
                <Button variant="ghost" size="icon" className="size-7" disabled title="课程模板将在第 5 期接入，暂不可用">
                  <Edit className="size-3.5" />
                </Button>
                <Button variant="ghost" size="icon" className="size-7" disabled title="课程模板将在第 5 期接入，暂不可用">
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
