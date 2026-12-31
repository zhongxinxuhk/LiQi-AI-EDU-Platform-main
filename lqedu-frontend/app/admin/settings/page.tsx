import { redirect } from "next/navigation";
import { useTranslations } from "@/lib/static-translations";
import { Save, Globe, Bell, Shield, Palette } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Separator } from "@/components/ui/separator";
import { FeishuIdpSettings } from "@/components/admin/feishu-idp-settings";
import { ChaoxingIdpSettings } from "@/components/admin/chaoxing-idp-settings";
import { TodayCampusIdpSettings } from "@/components/admin/today-campus-idp-settings";
import { SmtpMailSettings } from "@/components/admin/smtp-mail-settings";
import { AccountProfileSettings } from "@/components/account/account-profile-settings";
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
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2">
          <Save className="size-4" /> {t("save")}
        </Button>
      </div>

      <AccountProfileSettings identity={identity} />

      {/* 基础设置 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Globe className="size-4 text-primary" />
            {t("basic")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("platformName")}</label>
              <Input defaultValue="FORGE AI LAB 砺器 · 人工智能实验室" />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("platformUrl")}</label>
              <Input defaultValue="https://forge-ai-lab.example" />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("adminEmail")}</label>
              <Input defaultValue="admin@forge-ai-lab.example" />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("icpNumber")}</label>
              <Input defaultValue="京ICP备xxxxxxxx号" />
            </div>
          </div>
        </CardContent>
      </Card>

      {/* 通知设置 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Bell className="size-4 text-primary" />
            {t("notifications")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {[
            { label: t("emailNotify"), desc: t("emailNotifyDesc") },
            { label: t("smsNotify"), desc: t("smsNotifyDesc") },
            { label: t("systemNotify"), desc: t("systemNotifyDesc") },
          ].map((item) => (
            <div key={item.label} className="flex items-center justify-between rounded-lg border p-4">
              <div>
                <p className="text-sm font-medium">{item.label}</p>
                <p className="text-xs text-muted-foreground">{item.desc}</p>
              </div>
              <div className="flex h-6 w-11 cursor-pointer items-center rounded-full bg-primary p-0.5">
                <div className="size-5 translate-x-5 rounded-full bg-white transition-transform" />
              </div>
            </div>
          ))}
        </CardContent>
      </Card>

      {/* 安全设置 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Shield className="size-4 text-primary" />
            {t("security")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("sessionTimeout")}</label>
              <Input defaultValue="30" type="number" />
              <p className="text-xs text-muted-foreground">{t("sessionTimeoutDesc")}</p>
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("maxLoginAttempts")}</label>
              <Input defaultValue="5" type="number" />
              <p className="text-xs text-muted-foreground">{t("maxLoginAttemptsDesc")}</p>
            </div>
          </div>
          <Separator />
          <div className="flex items-center justify-between rounded-lg border p-4">
            <div>
              <p className="text-sm font-medium">{t("twoFactor")}</p>
              <p className="text-xs text-muted-foreground">{t("twoFactorDesc")}</p>
            </div>
            <div className="flex h-6 w-11 cursor-pointer items-center rounded-full bg-muted p-0.5">
              <div className="size-5 rounded-full bg-white transition-transform" />
            </div>
          </div>
        </CardContent>
      </Card>

      <FeishuIdpSettings />
      <ChaoxingIdpSettings />
      <TodayCampusIdpSettings />
      <SmtpMailSettings />

      {/* 外观设置 */}
      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Palette className="size-4 text-primary" />
            {t("appearance")}
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("defaultTheme")}</label>
              <div className="flex gap-2">
                <Button variant="outline" size="sm">{t("themeLight")}</Button>
                <Button variant="ghost" size="sm">{t("themeDark")}</Button>
                <Button variant="ghost" size="sm">{t("themeSystem")}</Button>
              </div>
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("primaryColor")}</label>
              <div className="flex gap-2">
                {["bg-purple-700", "bg-violet-700", "bg-fuchsia-700", "bg-amber-600"].map((color) => (
                  <div key={color} className={`size-8 cursor-pointer rounded-lg ${color} ring-2 ring-offset-2 ${color === "bg-purple-700" ? "ring-primary" : "ring-transparent"}`} />
                ))}
              </div>
            </div>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
