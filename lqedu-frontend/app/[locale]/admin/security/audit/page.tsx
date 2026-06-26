import { setRequestLocale } from "next-intl/server";
import { FileText, Search, Download, Filter, User, Shield, Database, LogOut } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminAuditPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <AuditContent />;
}

const AUDIT_LOGS = [
  { time: "2024-06-26 14:32:15", user: "管理员", action: "创建用户", target: "2024010089", ip: "10.0.1.100", result: "成功" },
  { time: "2024-06-26 14:28:03", user: "王教授", action: "发布实验", target: "CNN 图像分类", ip: "10.0.2.55", result: "成功" },
  { time: "2024-06-26 14:15:47", user: "未知", action: "登录失败", target: "admin", ip: "203.0.113.42", result: "失败" },
  { time: "2024-06-26 13:50:22", user: "系统", action: "自动清理容器", target: "30 个过期容器", ip: "-", result: "成功" },
  { time: "2024-06-26 13:22:11", user: "管理员", action: "修改配额", target: "GPU A100 配额", ip: "10.0.1.100", result: "成功" },
  { time: "2024-06-26 12:05:38", user: "李教授", action: "下载数据集", target: "ImageNet-1K", ip: "10.0.2.88", result: "成功" },
];

function AuditContent() {
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">操作日志</h1>
          <p className="text-sm text-muted-foreground">全量操作审计日志，支持搜索和导出</p>
        </div>
        <Button variant="outline" className="gap-2"><Download className="size-4" /> 导出日志</Button>
      </div>

      <div className="flex gap-3">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input placeholder="搜索用户、操作、目标..." className="h-9 pl-9" />
        </div>
        <Button variant="outline" size="sm" className="gap-1"><Filter className="size-3" /> 筛选</Button>
      </div>

      <Card>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full">
              <thead>
                <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                  <th className="px-4 py-3">时间</th>
                  <th className="px-4 py-3">用户</th>
                  <th className="px-4 py-3">操作</th>
                  <th className="px-4 py-3">目标</th>
                  <th className="px-4 py-3">IP</th>
                  <th className="px-4 py-3">结果</th>
                </tr>
              </thead>
              <tbody>
                {AUDIT_LOGS.map((log, i) => (
                  <tr key={i} className="border-b transition-colors hover:bg-accent/50">
                    <td className="px-4 py-3 text-xs font-mono text-muted-foreground">{log.time}</td>
                    <td className="px-4 py-3 text-sm">{log.user}</td>
                    <td className="px-4 py-3 text-sm">{log.action}</td>
                    <td className="px-4 py-3 text-sm text-muted-foreground">{log.target}</td>
                    <td className="px-4 py-3 text-xs font-mono text-muted-foreground">{log.ip}</td>
                    <td className="px-4 py-3">
                      <Badge variant={log.result === "成功" ? "default" : "destructive"} className="text-[10px]">
                        {log.result}
                      </Badge>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
