
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";

import { Badge } from "@/components/ui/badge";
import { getTranslations } from "@/lib/static-translations";


export default async function AdminCompliancePage() {
  return <ComplianceContent />;
}

const COMPLIANCE_ITEMS = [
  { categoryKey: "catIdentity", itemKey: "itemSso", status: "passed", detailKey: "detailSso" },
  { categoryKey: "catIdentity", itemKey: "itemMfa", status: "partial", detailKey: "detailMfa" },
  { categoryKey: "catDataSecurity", itemKey: "itemTls", status: "passed", detailKey: "detailTls" },
  { categoryKey: "catDataSecurity", itemKey: "itemStorageEncryption", status: "passed", detailKey: "detailStorageEncryption" },
  { categoryKey: "catDataSecurity", itemKey: "itemBackup", status: "passed", detailKey: "detailBackup" },
  { categoryKey: "catNetworkSecurity", itemKey: "itemNetworkIsolation", status: "passed", detailKey: "detailNetworkIsolation" },
  { categoryKey: "catNetworkSecurity", itemKey: "itemFirewall", status: "passed", detailKey: "detailFirewall" },
  { categoryKey: "catLogAudit", itemKey: "itemLogIntegrity", status: "passed", detailKey: "detailLogIntegrity" },
  { categoryKey: "catLogAudit", itemKey: "itemAnomalyDetection", status: "partial", detailKey: "detailAnomalyDetection" },
  { categoryKey: "catContainerSecurity", itemKey: "itemImageScan", status: "passed", detailKey: "detailImageScan" },
  { categoryKey: "catContainerSecurity", itemKey: "itemRuntimeIsolation", status: "passed", detailKey: "detailRuntimeIsolation" },
  { categoryKey: "catCompliance", itemKey: "itemMlps3", status: "in_progress", detailKey: "detailMlps3" },
];

function ComplianceContent() {
  const t = getTranslations("Admin.compliance");
  const passed = COMPLIANCE_ITEMS.filter((i) => i.status === "passed").length;
  const total = COMPLIANCE_ITEMS.length;

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t("title")}</h1>
        <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
      </div>

      {/* 合规概览 */}
      <div className="grid gap-4 sm:grid-cols-4">
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-2xl font-bold text-green-600">{passed}/{total}</p>
            <p className="text-xs text-muted-foreground">{t("statPassed")}</p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-2xl font-bold text-yellow-600">2</p>
            <p className="text-xs text-muted-foreground">{t("statPartial")}</p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-2xl font-bold text-blue-600">1</p>
            <p className="text-xs text-muted-foreground">{t("statInProgress")}</p>
          </CardContent>
        </Card>
        <Card>
          <CardContent className="p-4 text-center">
            <p className="text-2xl font-bold">{Math.round((passed / total) * 100)}%</p>
            <p className="text-xs text-muted-foreground">{t("statRate")}</p>
          </CardContent>
        </Card>
      </div>

      {/* 合规检查项 */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">{t("itemsTitle")}</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="space-y-2">
            {COMPLIANCE_ITEMS.map((item) => (
              <div key={item.itemKey} className="flex items-center gap-4 rounded-lg border p-3">
                <div className={`size-3 shrink-0 rounded-full ${item.status === "passed" ? "bg-green-500" : item.status === "partial" ? "bg-yellow-500" : "bg-blue-500"}`} />
                <div className="flex-1">
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-medium">{t(item.itemKey)}</span>
                    <Badge variant="outline" className="text-[10px]">{t(item.categoryKey)}</Badge>
                  </div>
                  <p className="text-xs text-muted-foreground">{t(item.detailKey)}</p>
                </div>
                <Badge variant={item.status === "passed" ? "default" : item.status === "partial" ? "secondary" : "outline"} className="text-[10px]">
                  {item.status === "passed" ? t("statusPassed") : item.status === "partial" ? t("statusPartial") : t("statusInProgress")}
                </Badge>
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
