import { Search, Filter, Bell, BellOff, CheckCircle } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";


export default async function AdminAlertsPage() {
  return <AlertsContent />;
}

const ALERTS = [
  { id: "A001", severity: "critical", titleKey: "alert1Title", sourceKey: "alert1Source", timeKey: "alert1Time", status: "active" },
  { id: "A002", severity: "warning", titleKey: "alert2Title", sourceKey: "alert2Source", timeKey: "alert2Time", status: "active" },
  { id: "A003", severity: "warning", titleKey: "alert3Title", sourceKey: "alert3Source", timeKey: "alert3Time", status: "acknowledged" },
  { id: "A004", severity: "info", titleKey: "alert4Title", sourceKey: "alert4Source", timeKey: "alert4Time", status: "resolved" },
  { id: "A005", severity: "critical", titleKey: "alert5Title", sourceKey: "alert5Source", timeKey: "alert5Time", status: "resolved" },
];

function AlertsContent() {
  const t = getTranslations("Admin.alerts");
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <div className="flex gap-2">
          {/* 原版即死控件；告警中心表与接口属第 5 期，先置灰，不假装能配置 */}
          <Button variant="outline" className="gap-2" disabled title={t("disabledHint")}>
            <BellOff className="size-4" /> {t("muteRules")}
          </Button>
          <Button variant="outline" className="gap-2" disabled title={t("disabledHint")}>
            <Bell className="size-4" /> {t("notifyPolicy")}
          </Button>
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: t("statCritical"), value: "2", color: "text-red-600", bg: "bg-red-100 dark:bg-red-950" },
          { label: t("statWarning"), value: "2", color: "text-yellow-600", bg: "bg-yellow-100 dark:bg-yellow-950" },
          { label: t("statInfo"), value: "1", color: "text-blue-600", bg: "bg-blue-100 dark:bg-blue-950" },
          { label: t("statusResolved"), value: "2", color: "text-green-600", bg: "bg-green-100 dark:bg-green-950" },
        ].map((stat) => (
          <Card key={stat.label}>
            <CardContent className={`p-4 text-center ${stat.bg} rounded-xl`}>
              <p className={`text-2xl font-bold ${stat.color}`}>{stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      <Card>
        <CardHeader className="flex flex-row items-center justify-between pb-3">
          <CardTitle className="text-base">{t("listTitle")}</CardTitle>
          <div className="flex gap-2">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input
                placeholder={t("searchPlaceholder")}
                className="h-8 w-48 pl-8 text-xs"
                disabled
                title={t("searchDisabledHint")}
              />
            </div>
            <Button variant="outline" size="sm" className="gap-1" disabled title={t("disabledHint")}>
              <Filter className="size-3" /> {t("filter")}
            </Button>
          </div>
        </CardHeader>
        <CardContent>
          <div className="space-y-2">
            {ALERTS.map((alert) => (
              <div key={alert.id} className="flex items-center gap-4 rounded-lg border p-3">
                <div className={`size-3 shrink-0 rounded-full ${alert.severity === "critical" ? "bg-red-500" : alert.severity === "warning" ? "bg-yellow-500" : "bg-blue-500"}`} />
                <div className="flex-1">
                  <p className="text-sm font-medium">{t(alert.titleKey)}</p>
                  <p className="text-xs text-muted-foreground">{t(alert.sourceKey)} · {t(alert.timeKey)}</p>
                </div>
                <Badge variant={alert.status === "active" ? "destructive" : alert.status === "acknowledged" ? "secondary" : "outline"} className="text-[10px]">
                  {t(alert.status === "active" ? "statusActive" : alert.status === "acknowledged" ? "statusAcknowledged" : "statusResolved")}
                </Badge>
                {alert.status === "active" && (
                  <Button variant="ghost" size="sm" className="gap-1 text-xs" disabled title={t("ackDisabledHint")}>
                    <CheckCircle className="size-3.5" /> {t("ack")}
                  </Button>
                )}
              </div>
            ))}
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
