import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import { Settings, Save, Globe, Bell, Shield, Database, Mail, Palette } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Separator } from "@/components/ui/separator";
import { FeishuIdpSettings } from "@/components/admin/feishu-idp-settings";

type Props = { params: Promise<{ locale: string }> };

export default async function AdminSettingsPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);
  return <SettingsContent />;
}

function SettingsContent() {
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
              <Input defaultValue="LiQi AI 实训平台" />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("platformUrl")}</label>
              <Input defaultValue="https://edu.liqi.ai" />
            </div>
            <div className="space-y-1.5">
              <label className="text-sm font-medium">{t("adminEmail")}</label>
              <Input defaultValue="admin@liqi.ai" />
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
                {["bg-blue-600", "bg-purple-600", "bg-green-600", "bg-orange-600"].map((color) => (
                  <div key={color} className={`size-8 cursor-pointer rounded-lg ${color} ring-2 ring-offset-2 ${color === "bg-blue-600" ? "ring-primary" : "ring-transparent"}`} />
                ))}
              </div>
            </div>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
