import { getTranslations } from "@/lib/static-translations";
import type { ApplicationDetail } from "@/lib/applications";

export function ApplicationDetailView({ item }: { item: ApplicationDetail }) {
  const t = getTranslations("Student.applications");
  return <dl className="space-y-3 text-sm">
    <div><dt className="text-muted-foreground">{t("detailLabel")}</dt><dd className="whitespace-pre-wrap break-words">{item.detail || "—"}</dd></div>
    {item.status !== "PENDING" && <>
      <div><dt className="text-muted-foreground">{t("reviewComment")}</dt><dd className="whitespace-pre-wrap break-words">{item.reviewComment || "—"}</dd></div>
      <div><dt className="text-muted-foreground">{t("reviewedAt")}</dt><dd>{item.reviewedAt ? new Date(item.reviewedAt).toLocaleString("zh-CN") : "—"}</dd></div>
    </>}
    <div className="text-muted-foreground">{t("fulfillmentNote")}</div>
  </dl>;
}
