import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import { Shield, Plus, Edit, Check, X } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminRolesPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <RolesContent />;
}

const ROLES = [
  { name: "管理员", desc: "平台全量管理权限", users: 5, permissions: ["用户管理", "课程管理", "资源调度", "系统设置", "安全审计"] },
  { name: "教师", desc: "课程、实验、成绩管理", users: 386, permissions: ["课程管理", "实验管理", "成绩管理", "学生监控"] },
  { name: "学生", desc: "学习、实验、考试", users: 2456, permissions: ["课程学习", "在线实验", "考试考核", "AI 实训"] },
  { name: "科研人员", desc: "数据集、训练、复现", users: 42, permissions: ["数据集管理", "模型训练", "实验复现", "GPU 申请"] },
];

function RolesContent() {
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold">角色权限</h1>
          <p className="text-sm text-muted-foreground">管理平台角色和权限配置</p>
        </div>
        <Button className="gap-2"><Plus className="size-4" /> 新建角色</Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        {ROLES.map((role) => (
          <Card key={role.name}>
            <CardContent className="p-5">
              <div className="flex items-start justify-between">
                <div className="flex items-center gap-3">
                  <div className="flex size-10 items-center justify-center rounded-xl bg-purple-100 dark:bg-purple-950">
                    <Shield className="size-5 text-purple-600" />
                  </div>
                  <div>
                    <h3 className="text-sm font-semibold">{role.name}</h3>
                    <p className="text-xs text-muted-foreground">{role.desc}</p>
                  </div>
                </div>
                <Badge variant="secondary" className="text-[10px]">{role.users} 人</Badge>
              </div>
              <div className="mt-4 flex flex-wrap gap-1.5">
                {role.permissions.map((p) => (
                  <span key={p} className="inline-flex items-center gap-1 rounded-md bg-muted px-2 py-0.5 text-xs">
                    <Check className="size-3 text-green-500" /> {p}
                  </span>
                ))}
              </div>
              <div className="mt-3 flex justify-end">
                <Button variant="ghost" size="sm" className="gap-1"><Edit className="size-3.5" /> 编辑</Button>
              </div>
            </CardContent>
          </Card>
        ))}
      </div>
    </div>
  );
}
