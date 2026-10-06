"use client";

import { Settings } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";
import { Card, CardContent } from "@/components/ui/card";
import { PreferenceToggle } from "@/components/student/preference-toggle";
import {
  NotIntegratedNote,
  PreferenceError,
  PreferenceLoading,
  SavingHint,
} from "@/components/student/preference-feedback";
import { useStudentPreferences } from "@/lib/student/preferences";

/**
 * 消息接收管理（接收渠道开关）。
 *
 * <p>对应后端偏好键 {@code channel.*}。注意：这里保存的是「学生希望用哪些渠道接收」，
 * 邮件 / 短信 / 企业微信的<b>实际下发通道</b>尚未接入，由后端 {@code notIntegrated} 声明。
 */
const CHANNELS = [
  { key: "channel.inapp", labelKey: "receive.channels.inapp.label", descKey: "receive.channels.inapp.desc" },
  { key: "channel.email", labelKey: "receive.channels.email.label", descKey: "receive.channels.email.desc" },
  { key: "channel.sms", labelKey: "receive.channels.sms.label", descKey: "receive.channels.sms.desc" },
  { key: "channel.wecom", labelKey: "receive.channels.wecom.label", descKey: "receive.channels.wecom.desc" },
] as const;

export function ReceiveManageContent() {
  const t = getTranslations("Student.notifications");
  const { preferences, notIntegrated, loading, saving, error, update, reload } =
    useStudentPreferences();

  const hasData = Object.keys(preferences).length > 0;

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Settings className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">{t("receive.title")}</h1>
        <SavingHint saving={saving} label={t("common.saving")} />
      </div>

      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">{t("receive.title")}</p>
            <p className="text-xs text-muted-foreground mt-0.5">{t("receive.subtitle")}</p>
          </div>

          {loading ? (
            <PreferenceLoading label={t("receive.loading")} />
          ) : !hasData ? (
            <PreferenceError
              message={error ?? t("receive.loadFailed")}
              retryLabel={t("common.retry")}
              onRetry={() => void reload()}
            />
          ) : (
            <>
              {CHANNELS.map((item) => (
                <div
                  key={item.key}
                  className="flex items-center justify-between border-t px-5 py-3.5"
                >
                  <div>
                    <p className="text-sm font-medium">{t(item.labelKey)}</p>
                    <p className="text-xs text-muted-foreground">{t(item.descKey)}</p>
                  </div>
                  <PreferenceToggle
                    checked={preferences[item.key] === true}
                    label={t(item.labelKey)}
                    onChange={(next) => void update({ [item.key]: next })}
                  />
                </div>
              ))}
              {error && (
                <p className="border-t px-5 py-3 text-xs text-destructive">{error}</p>
              )}
            </>
          )}
        </CardContent>
      </Card>

      <NotIntegratedNote
        items={notIntegrated}
        badgeLabel={t("common.notIntegratedBadge")}
        title={t("common.notIntegratedTitle")}
      />
    </div>
  );
}
