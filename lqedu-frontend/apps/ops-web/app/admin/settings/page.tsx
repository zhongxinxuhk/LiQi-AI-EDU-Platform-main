import { redirect } from "next/navigation";
import { useTranslations } from "@/lib/static-translations";
import { FeishuIdpSettings } from "@/components/admin/feishu-idp-settings";
import { ChaoxingIdpSettings } from "@/components/admin/chaoxing-idp-settings";
import { TodayCampusIdpSettings } from "@/components/admin/today-campus-idp-settings";
import { SmtpMailSettings } from "@/components/admin/smtp-mail-settings";
import { AccountProfileSettings } from "@/components/account/account-profile-settings";
import { AdminSystemPreferences } from "@/components/admin/admin-system-preferences";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";

export default async function AdminSettingsPage() {
  let identity;
  try {
    identity = await getCurrentIdentity();
  } catch (error) {
    if (error instanceof UserNotFoundError) {
      await deleteSession();
      redirect("/login");
    }
    throw error;
  }
  return <SettingsContent identity={identity} />;
}

function SettingsContent({ identity }: { identity: AuthenticatedIdentity | null }) {
  const t = useTranslations("Admin.settings");

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">{t("title")}</h1>
        <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
      </div>

      <AccountProfileSettings identity={identity} />
      <AdminSystemPreferences />
      <FeishuIdpSettings />
      <ChaoxingIdpSettings />
      <TodayCampusIdpSettings />
      <SmtpMailSettings />
    </div>
  );
}
