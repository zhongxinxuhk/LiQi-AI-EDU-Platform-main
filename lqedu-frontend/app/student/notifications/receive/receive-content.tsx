"use client";

import { Settings } from "lucide-react";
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
  { key: "channel.inapp", label: "站内消息", desc: "通过平台内部消息中心接收" },
  { key: "channel.email", label: "邮件通知", desc: "将重要消息同步发送到邮箱" },
  { key: "channel.sms", label: "短信通知", desc: "紧急消息通过短信提醒" },
  { key: "channel.wecom", label: "企业微信", desc: "同步推送到企业微信" },
] as const;

export function ReceiveManageContent() {
  const { preferences, notIntegrated, loading, saving, error, update, reload } =
    useStudentPreferences();

  const hasData = Object.keys(preferences).length > 0;

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Settings className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">消息接收管理</h1>
        <SavingHint saving={saving} label="保存中…" />
      </div>

      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">消息接收管理</p>
            <p className="mt-0.5 text-xs text-muted-foreground">
              管理您接收消息的渠道，确保重要信息不遗漏。
            </p>
          </div>

          {loading ? (
            <PreferenceLoading label="正在加载渠道偏好…" />
          ) : !hasData ? (
            <PreferenceError
              message={error ?? "渠道偏好加载失败。"}
              retryLabel="重试"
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
