"use client";

import { Filter } from "lucide-react";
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
 * 行的标题与说明是 UI 文案常量，不是业务数据。
 */
const NOTIFICATION_TYPES = [
  { key: "notify.course", label: "课程通知", desc: "课程更新、新作业、考试安排" },
  { key: "notify.experiment", label: "实验通知", desc: "实验环境就绪、截止提醒、评分完成" },
  { key: "notify.system", label: "系统通知", desc: "平台维护、功能更新、安全提醒" },
  { key: "notify.approval", label: "审批通知", desc: "资源申请、环境续期等审批结果" },
  { key: "notify.competition", label: "竞赛通知", desc: "竞赛报名、赛程更新、成绩公布" },
  { key: "notify.grade", label: "成绩通知", desc: "考试成绩发布、作业评分" },
] as const;

export function BasicManageContent() {
  const { preferences, notIntegrated, loading, saving, error, update, reload } =
    useStudentPreferences();

  const hasData = Object.keys(preferences).length > 0;

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Filter className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">基本接收管理</h1>
        <SavingHint saving={saving} label="保存中…" />
      </div>

      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">基本接收管理</p>
            <p className="mt-0.5 text-xs text-muted-foreground">
              选择您希望接收的消息类型，开关即时保存。
            </p>
          </div>

          {loading ? (
            <PreferenceLoading label="正在加载通知偏好…" />
          ) : !hasData ? (
            <PreferenceError
              message={error ?? "通知偏好加载失败。"}
              retryLabel="重试"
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
