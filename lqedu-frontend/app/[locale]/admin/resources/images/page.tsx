import { setRequestLocale } from "next-intl/server";
import { Package, Plus, Search, RefreshCw, Trash2, Download, Eye } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminImagesPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <ImagesContent />;
}

const IMAGES = [
  { name: "python-ml:v2.1", size: "2.4GB", base: "Ubuntu 22.04", status: "active", lastUsed: "10 分钟前", usageCount: 156 },
  { name: "pytorch-gpu:v2.0", size: "5.8GB", base: "CUDA 12.1", status: "active", lastUsed: "30 分钟前", usageCount: 89 },
  { name: "jupyter-base:v1.5", size: "1.2GB", base: "Ubuntu 22.04", status: "active", lastUsed: "1 小时前", usageCount: 234 },
  { name: "vscode-web:v1.3", size: "800MB", base: "Debian 12", status: "active", lastUsed: "2 小时前", usageCount: 67 },
  { name: "langchain:v1.0", size: "3.1GB", base: "Python 3.11", status: "draft", lastUsed: "未使用", usageCount: 0 },
];

function ImagesContent() {
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">镜像管理</h1>
          <p className="text-sm text-muted-foreground">管理实验环境容器镜像</p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" className="gap-2"><RefreshCw className="size-4" /> 拉取</Button>
          <Button className="gap-2"><Plus className="size-4" /> 构建镜像</Button>
        </div>
      </div>

      <div className="relative max-w-sm">
        <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
        <Input placeholder="搜索镜像名称..." className="h-9 pl-9" />
      </div>

      <div className="space-y-3">
        {IMAGES.map((img) => (
          <Card key={img.name} className="transition-shadow hover:shadow-md">
            <CardContent className="flex items-center gap-4 p-4">
              <div className="flex size-12 items-center justify-center rounded-xl bg-indigo-100 dark:bg-indigo-950">
                <Package className="size-6 text-indigo-600" />
              </div>
              <div className="flex-1">
                <div className="flex items-center gap-2">
                  <span className="font-mono text-sm font-semibold">{img.name}</span>
                  <Badge variant={img.status === "active" ? "default" : "secondary"} className="text-[10px]">
                    {img.status === "active" ? "启用" : "草稿"}
                  </Badge>
                </div>
                <div className="mt-0.5 flex items-center gap-3 text-xs text-muted-foreground">
                  <span>基础: {img.base}</span>
                  <span>大小: {img.size}</span>
                  <span>最后使用: {img.lastUsed}</span>
                </div>
              </div>
              <div className="text-center">
                <p className="text-lg font-bold">{img.usageCount}</p>
                <p className="text-xs text-muted-foreground">使用次数</p>
              </div>
              <div className="flex gap-1">
                <Button variant="ghost" size="icon" className="size-8"><Eye className="size-4" /></Button>
                <Button variant="ghost" size="icon" className="size-8"><Download className="size-4" /></Button>
                <Button variant="ghost" size="icon" className="size-8 text-destructive"><Trash2 className="size-4" /></Button>
              </div>
            </CardContent>
          </Card>
        ))}
      </div>
    </div>
  );
}
