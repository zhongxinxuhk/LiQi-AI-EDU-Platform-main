"use client";

import { Volume2 } from "lucide-react";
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
 * 语音接收管理。
 *
 * <p>对应后端偏好键 {@code voice.*}。「免打扰时段」目前是固定 22:00 - 08:00 的布尔开关
 * （而非可配置时间区间）—— 时间区间需要独立配置结构与下发通道，属未接入范围。
 */
const VOICE_OPTIONS = [
  { key: "voice.enabled", labelKey: "voice.options.enabled.label", descKey: "voice.options.enabled.desc" },
  { key: "voice.dnd", labelKey: "voice.options.dnd.label", descKey: "voice.options.dnd.desc" },
  { key: "voice.urgentOnly", labelKey: "voice.options.urgentOnly.label", descKey: "voice.options.urgentOnly.desc" },
] as const;

export function VoiceManageContent() {
  const t = getTranslations("Student.notifications");
  const { preferences, notIntegrated, loading, saving, error, update, reload } =
    useStudentPreferences();

  const hasData = Object.keys(preferences).length > 0;

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Volume2 className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">{t("voice.title")}</h1>
        <SavingHint saving={saving} label={t("common.saving")} />
      </div>

      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">{t("voice.title")}</p>
            <p className="text-xs text-muted-foreground mt-0.5">{t("voice.subtitle")}</p>
          </div>

          {loading ? (
            <PreferenceLoading label={t("voice.loading")} />
          ) : !hasData ? (
            <PreferenceError
              message={error ?? t("voice.loadFailed")}
              retryLabel={t("common.retry")}
              onRetry={() => void reload()}
            />
          ) : (
            <>
              {VOICE_OPTIONS.map((item) => (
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
