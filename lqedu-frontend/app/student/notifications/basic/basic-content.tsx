"use client";

import { Filter } from "lucide-react";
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
 * 基本接收管理（消息类型开关）。
 *
 * <p>开关状态来自后端偏好接口（键 {@code notify.*}），点击即落库，刷新不丢。
 * 行的标题与说明走 {@code zh.json}（Student.notifications.basic.types.*），不是业务数据。
 */
const NOTIFICATION_TYPES = [
  { key: "notify.course", labelKey: "basic.types.course.label", descKey: "basic.types.course.desc" },
  { key: "notify.experiment", labelKey: "basic.types.experiment.label", descKey: "basic.types.experiment.desc" },
  { key: "notify.system", labelKey: "basic.types.system.label", descKey: "basic.types.system.desc" },
  { key: "notify.approval", labelKey: "basic.types.approval.label", descKey: "basic.types.approval.desc" },
  { key: "notify.competition", labelKey: "basic.types.competition.label", descKey: "basic.types.competition.desc" },
  { key: "notify.grade", labelKey: "basic.types.grade.label", descKey: "basic.types.grade.desc" },
] as const;

export function BasicManageContent() {
  const t = getTranslations("Student.notifications");
  const { preferences, notIntegrated, loading, saving, error, update, reload } =
    useStudentPreferences();

  const hasData = Object.keys(preferences).length > 0;

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Filter className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">{t("basic.title")}</h1>
        <SavingHint saving={saving} label={t("common.saving")} />
      </div>

      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">{t("basic.title")}</p>
            <p className="text-xs text-muted-foreground mt-0.5">{t("basic.subtitle")}</p>
          </div>

          {loading ? (
            <PreferenceLoading label={t("basic.loading")} />
          ) : !hasData ? (
            <PreferenceError
              message={error ?? t("basic.loadFailed")}
              retryLabel={t("common.retry")}
              onRetry={() => void reload()}
            />
          ) : (
            <>
              {NOTIFICATION_TYPES.map((item) => (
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
