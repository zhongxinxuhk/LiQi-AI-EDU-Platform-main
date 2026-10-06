"use client";

import { Bot } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";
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
  { key: "dingtalk", nameKey: "robot.bots.dingtalk.name", descKey: "robot.bots.dingtalk.desc" },
  { key: "wecom", nameKey: "robot.bots.wecom.name", descKey: "robot.bots.wecom.desc" },
  { key: "feishu", nameKey: "robot.bots.feishu.name", descKey: "robot.bots.feishu.desc" },
  { key: "slack", nameKey: "robot.bots.slack.name", descKey: "robot.bots.slack.desc" },
] as const;

export function RobotManageContent() {
  const t = getTranslations("Student.notifications");
  // 本页只消费 notIntegrated（能力缺口声明）；偏好子集不参与渲染。
  const { notIntegrated, loading, error, reload } = useStudentPreferences();

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Bot className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">{t("robot.title")}</h1>
        <Badge variant="outline" className="text-[11px]">
          {t("common.notIntegratedBadge")}
        </Badge>
      </div>

      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">{t("robot.title")}</p>
            <p className="text-xs text-muted-foreground mt-0.5">{t("robot.subtitle")}</p>
          </div>

          {ROBOTS.map((bot) => (
            <div
              key={bot.key}
              className="flex items-center justify-between border-t px-5 py-3.5"
            >
              <div className="flex items-center gap-3">
                <div className="flex size-8 items-center justify-center rounded-lg bg-muted">
                  <Bot className="size-4 text-muted-foreground" />
                </div>
                <div>
                  <p className="text-sm font-medium">{t(bot.nameKey)}</p>
                  <p className="text-xs text-muted-foreground">{t(bot.descKey)}</p>
                </div>
              </div>
              <div className="flex items-center gap-2">
                <Badge variant="outline" className="text-[11px]">
                  {t("common.notIntegratedBadge")}
                </Badge>
                <Button
                  variant="outline"
                  size="sm"
                  className="h-7 text-xs"
                  disabled
                  title={t("robot.configureTitle")}
                >
                  {t("robot.configure")}
                </Button>
              </div>
            </div>
          ))}
        </CardContent>
      </Card>

      {loading ? (
        <PreferenceLoading label={t("robot.loading")} />
      ) : error ? (
        <PreferenceError
          message={error}
          retryLabel={t("common.retry")}
          onRetry={() => void reload()}
        />
      ) : (
        <NotIntegratedNote
          items={notIntegrated}
          badgeLabel={t("common.notIntegratedBadge")}
          title={t("robot.notIntegratedTitle")}
        />
      )}
    </div>
  );
}
