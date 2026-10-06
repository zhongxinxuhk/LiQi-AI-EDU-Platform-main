import { AuditLogViewer } from "@/components/account/audit-log-viewer";
import { getTranslations } from "@/lib/static-translations";

export default async function AdminAuditPage() {
  const t = getTranslations("Admin.audit");
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t("title")}</h1>
        <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
      </div>
      <AuditLogViewer
        endpoint="/api/admin/audit/logs"
        title={t("viewerTitle")}
        description={t("viewerDescription")}
        showActor
      />
    </div>
  );
}
