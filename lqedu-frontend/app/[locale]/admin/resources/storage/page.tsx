import { setRequestLocale } from "next-intl/server";
import { HardDrive, Database, FileText, Users, RefreshCw, Trash2, Settings } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminStoragePage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <StorageContent />;
}

const STORAGE_POOLS = [
  { name: "对象存储 (MinIO)", type: "课程资源、数据集、模型权重", total: "5TB", used: "2.4TB", usage: 48 },
  { name: "用户目录 (PVC)", type: "学生实验文件、代码", total: "10TB", used: "6.8TB", usage: 68 },
  { name: "镜像仓库 (Harbor)", type: "容器镜像、依赖缓存", total: "2TB", used: "1.2TB", usage: 60 },
  { name: "数据库 (PostgreSQL)", type: "用户数据、课程数据、成绩", total: "500GB", used: "120GB", usage: 24 },
];

function StorageContent() {
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">存储管理</h1>
          <p className="text-sm text-muted-foreground">管理平台存储资源、用量和清理策略</p>
        </div>
        <Button variant="outline" className="gap-2"><RefreshCw className="size-4" /> 刷新</Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[
          { label: "总容量", value: "17.5TB", color: "text-blue-600" },
          { label: "已使用", value: "10.4TB", color: "text-orange-600" },
          { label: "可用", value: "7.1TB", color: "text-green-600" },
          { label: "使用率", value: "59%", color: "text-purple-600" },
        ].map((stat) => (
          <Card key={stat.label}>
            <CardContent className="p-4 text-center">
              <p className={`text-2xl font-bold ${stat.color}`}>{stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-base">存储池</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="space-y-4">
            {STORAGE_POOLS.map((pool) => (
              <div key={pool.name} className="rounded-lg border p-4">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <HardDrive className="size-5 text-primary" />
                    <div>
                      <p className="text-sm font-medium">{pool.name}</p>
                      <p className="text-xs text-muted-foreground">{pool.type}</p>
                    </div>
                  </div>
                  <div className="flex items-center gap-4 text-sm">
                    <span className="text-muted-foreground">{pool.used} / {pool.total}</span>
                    <Badge variant={pool.usage > 80 ? "destructive" : "secondary"} className="text-[10px]">{pool.usage}%</Badge>
                    <Button variant="ghost" size="icon" className="size-7"><Settings className="size-3.5" /></Button>
                  </div>
                </div>
                <div className="mt-3 h-2 w-full overflow-hidden rounded-full bg-muted">
                  <div className={`h-full rounded-full ${pool.usage > 80 ? "bg-red-500" : pool.usage > 60 ? "bg-orange-500" : "bg-blue-500"}`} style={{ width: `${pool.usage}%` }} />
                </div>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
