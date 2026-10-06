import { AccountProfileSettings } from "@/components/account/account-profile-settings";
import { AuditLogViewer } from "@/components/account/audit-log-viewer";
import { getTranslations } from "@/lib/static-translations";
import { getCurrentIdentity, redirectToLoginAfterUserRemoved, UserNotFoundError } from "@/lib/auth/current-user";

export default async function TeacherSettingsPage() {
  const t = getTranslations("Teacher.settings");
  let identity;
  try {
    identity = await getCurrentIdentity();
  } catch (error) {
    if (error instanceof UserNotFoundError) {
      // 不能在此直接 deleteSession()（RSC 渲染期写 cookie 会 500），见该函数注释
      redirectToLoginAfterUserRemoved();
    }
    throw error;
  }
  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t("title")}</h1>
        <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
      </div>
      <AccountProfileSettings identity={identity} />
      <AuditLogViewer
        endpoint="/api/auth/audit/logs"
        title={t("auditTitle")}
        description={t("auditDescription")}
      />
    </div>
  );
}
