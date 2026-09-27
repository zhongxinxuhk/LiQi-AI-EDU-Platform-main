"use client";

import { Volume2 } from "lucide-react";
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
  { key: "voice.enabled", label: "语音通知", desc: "接收消息时播放语音提示" },
  { key: "voice.dnd", label: "免打扰时段", desc: "22:00 - 08:00 不播放语音" },
  { key: "voice.urgentOnly", label: "仅紧急消息", desc: "只对审批和系统紧急消息语音播报" },
] as const;

export function VoiceManageContent() {
  const { preferences, notIntegrated, loading, saving, error, update, reload } =
    useStudentPreferences();

  const hasData = Object.keys(preferences).length > 0;

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Volume2 className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">语音接收管理</h1>
        <SavingHint saving={saving} label="保存中…" />
      </div>

      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">语音接收管理</p>
            <p className="mt-0.5 text-xs text-muted-foreground">
              开启语音通知后，重要消息将通过语音播报提醒。
            </p>
          </div>

          {loading ? (
            <PreferenceLoading label="正在加载语音偏好…" />
          ) : !hasData ? (
            <PreferenceError
              message={error ?? "语音偏好加载失败。"}
              retryLabel="重试"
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
                    <p className="text-sm font-medium">{item.label}</p>
                    <p className="text-xs text-muted-foreground">{item.desc}</p>
                  </div>
                  <PreferenceToggle
                    checked={preferences[item.key] === true}
                    label={item.label}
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
        badgeLabel="未接入"
        title="以下能力尚未接入，偏好仅记录您的意愿"
      />
    </div>
  );
}
