import { HardDrive, RefreshCw, Settings } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";


export default async function AdminStoragePage() {
  return <StorageContent />;
}

const STORAGE_POOLS = [
  { nameKey: "pool1Name", typeKey: "pool1Type", total: "5TB", used: "2.4TB", usage: 48 },
  { nameKey: "pool2Name", typeKey: "pool2Type", total: "10TB", used: "6.8TB", usage: 68 },
  { nameKey: "pool3Name", typeKey: "pool3Type", total: "2TB", used: "1.2TB", usage: 60 },
  { nameKey: "pool4Name", typeKey: "pool4Type", total: "500GB", used: "120GB", usage: 24 },
];

function StorageContent() {
  const t = getTranslations("Admin.storage");
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        {/* 原版即死控件；存储数据依赖外部存储接入（C 类，见第 7 期），先置灰 */}
        <Button variant="outline" className="gap-2" disabled title={t("refreshDisabledHint")}>
          <RefreshCw className="size-4" /> {t("refresh")}
        </Button>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {[
          { label: t("statTotal"), value: "17.5TB", color: "text-blue-600" },
          { label: t("statUsed"), value: "10.4TB", color: "text-orange-600" },
          { label: t("statAvailable"), value: "7.1TB", color: "text-green-600" },
          { label: t("statUsage"), value: "59%", color: "text-purple-600" },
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
          <CardTitle className="text-base">{t("poolsTitle")}</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="space-y-4">
            {STORAGE_POOLS.map((pool) => (
              <div key={pool.nameKey} className="rounded-lg border p-4">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <HardDrive className="size-5 text-primary" />
                    <div>
                      <p className="text-sm font-medium">{t(pool.nameKey)}</p>
                      <p className="text-xs text-muted-foreground">{t(pool.typeKey)}</p>
                    </div>
                  </div>
                  <div className="flex items-center gap-4 text-sm">
                    <span className="text-muted-foreground">{pool.used} / {pool.total}</span>
                    <Badge variant={pool.usage > 80 ? "destructive" : "secondary"} className="text-[10px]">{pool.usage}%</Badge>
                    <Button variant="ghost" size="icon" className="size-7" disabled title={t("poolSettingsDisabledHint")}>
                      <Settings className="size-3.5" />
                    </Button>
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
