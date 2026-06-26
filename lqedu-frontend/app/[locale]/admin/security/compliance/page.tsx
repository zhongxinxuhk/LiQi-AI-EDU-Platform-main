import { setRequestLocale } from "next-intl/server";
import { Shield, CheckCircle, AlertTriangle, Clock, FileText, Lock, Database, Network } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminCompliancePage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <ComplianceContent />;
}

const COMPLIANCE_ITEMS = [
  { category: "身份认证", item: "统一身份认证接入", status: "passed", detail: "已对接校园 CAS" },
  { category: "身份认证", item: "多因素认证 (MFA)", status: "partial", detail: "管理员已启用，教师/学生待推广" },
  { category: "数据安全", item: "数据传输加密 (TLS 1.3)", status: "passed", detail: "全站 HTTPS" },
  { category: "数据安全", item: "数据存储加密", status: "passed", detail: "AES-256 加密" },
  { category: "数据安全", item: "数据备份与恢复", status: "passed", detail: "每日自动备份，恢复演练通过" },
  { category: "网络安全", item: "网络隔离策略", status: "passed", detail: "容器网络与宿主隔离" },
  { category: "网络安全", item: "防火墙规则", status: "passed", detail: "最小权限原则" },
  { category: "日志审计", item: "操作日志完整性", status: "passed", detail: "全量操作日志，保留 180 天" },
  { category: "日志审计", item: "异常行为检测", status: "partial", detail: "基础规则已配置，AI 检测待接入" },
  { category: "容器安全", item: "容器镜像扫描", status: "passed", detail: "Harbor 集成 Trivy 扫描" },
  { category: "容器安全", item: "容器运行时隔离", status: "passed", detail: "gVisor 沙箱" },
  { category: "等保合规", item: "等保 2.0 三级", status: "in_progress", detail: "整改中，预计 Q3 完成" },
];

function ComplianceContent() {
  const passed = COMPLIANCE_ITEMS.filter((i) => i.status === "passed").length;
  const total = COMPLIANCE_ITEMS.length;

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">等保合规</h1>
        <p className="text-sm text-muted-foreground">网络安全等级保护 2.0 合规检查与整改跟踪</p>
      </div>

      {/* 合规概览 */}
      <div className="grid gap-4 sm:grid-cols-4">
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-2xl font-bold text-green-600">{passed}/{total}</p>
            <p className="text-xs text-muted-foreground">通过项</p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-2xl font-bold text-yellow-600">2</p>
            <p className="text-xs text-muted-foreground">部分通过</p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-2xl font-bold text-blue-600">1</p>
            <p className="text-xs text-muted-foreground">整改中</p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-2xl font-bold">{Math.round((passed / total) * 100)}%</p>
            <p className="text-xs text-muted-foreground">合规率</p>
          </CardContent>
        </Card>
      </div>

      {/* 合规检查项 */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">合规检查项</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="space-y-2">
            {COMPLIANCE_ITEMS.map((item, i) => (
              <div key={i} className="flex items-center gap-4 rounded-lg border p-3">
                <div className={`size-3 shrink-0 rounded-full ${item.status === "passed" ? "bg-green-500" : item.status === "partial" ? "bg-yellow-500" : "bg-blue-500"}`} />
                <div className="flex-1">
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-medium">{item.item}</span>
                    <Badge variant="outline" className="text-[10px]">{item.category}</Badge>
                  </div>
                  <p className="text-xs text-muted-foreground">{item.detail}</p>
                </div>
                <Badge variant={item.status === "passed" ? "default" : item.status === "partial" ? "secondary" : "outline"} className="text-[10px]">
                  {item.status === "passed" ? "通过" : item.status === "partial" ? "部分通过" : "整改中"}
                </Badge>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
