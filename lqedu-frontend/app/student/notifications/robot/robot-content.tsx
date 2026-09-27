"use client";

import { Bot } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import {
  NotIntegratedNote,
  PreferenceError,
  PreferenceLoading,
} from "@/components/student/preference-feedback";
import { useStudentPreferences } from "@/lib/student/preferences";

/**
 * 机器人接收管理。
 *
 * <p>本页<b>没有真实数据源</b>：机器人（钉钉 / 企业微信 / 飞书 / Slack）Webhook 配置
 * 需要后端存储、密钥管理与下发通道，均未接入。因此这里：
 * <ul>
 *   <li>不展示任何「已配置」的假状态；</li>
 *   <li>「配置」按钮显式禁用并标注「未接入」；</li>
 *   <li>缺口明细取自后端 {@code notIntegrated}，不在前端硬编码能力描述。</li>
 * </ul>
 */
const ROBOTS = [
  { name: "钉钉机器人", desc: "推送到钉钉群组" },
  { name: "企业微信机器人", desc: "推送到企业微信群" },
  { name: "飞书机器人", desc: "推送到飞书群组" },
  { name: "Slack Webhook", desc: "推送到 Slack 频道" },
] as const;

export function RobotManageContent() {
  // 本页只消费 notIntegrated（能力缺口声明）；偏好子集不参与渲染。
  const { notIntegrated, loading, error, reload } = useStudentPreferences();

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Bot className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">机器人接收管理</h1>
        <Badge variant="outline" className="text-[11px]">
          未接入
        </Badge>
      </div>

      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">机器人接收管理</p>
            <p className="mt-0.5 text-xs text-muted-foreground">
              将消息推送到第三方平台群组。该能力尚未接入，暂无法配置。
            </p>
          </div>

          {ROBOTS.map((bot) => (
            <div
              key={bot.name}
              className="flex items-center justify-between border-t px-5 py-3.5"
            >
              <div className="flex items-center gap-3">
                <div className="flex size-8 items-center justify-center rounded-lg bg-muted">
                  <Bot className="size-4 text-muted-foreground" />
                </div>
                <div>
                  <p className="text-sm font-medium">{bot.name}</p>
                  <p className="text-xs text-muted-foreground">{bot.desc}</p>
                </div>
              </div>
              <div className="flex items-center gap-2">
                <Badge variant="outline" className="text-[11px]">
                  未接入
                </Badge>
                <Button
                  variant="outline"
                  size="sm"
                  className="h-7 text-xs"
                  disabled
                  title="机器人下发通道尚未接入"
                >
                  配置
                </Button>
              </div>
            </div>
          ))}
        </CardContent>
      </Card>

      {loading ? (
        <PreferenceLoading label="正在加载能力声明…" />
      ) : error ? (
        <PreferenceError
          message={error}
          retryLabel="重试"
          onRetry={() => void reload()}
        />
      ) : (
        <NotIntegratedNote
          items={notIntegrated}
          badgeLabel="未接入"
          title="机器人通道接入计划"
        />
      )}
    </div>
  );
}
