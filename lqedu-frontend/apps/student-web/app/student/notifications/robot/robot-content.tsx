"use client";

import { useState } from "react";
import { Bot, CheckCircle2, Trash2 } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { usePersistedPrefs } from "@/lib/student-notification-prefs";

const BOTS = [
  { key: "feishu", name: "飞书机器人", desc: "推送到飞书自定义群机器人 Webhook", placeholder: "https://open.feishu.cn/open-apis/bot/v2/hook/..." },
  { key: "dingtalk", name: "钉钉机器人", desc: "推送到钉钉群组 Webhook", placeholder: "https://oapi.dingtalk.com/robot/send?access_token=..." },
  { key: "wecom", name: "企业微信机器人", desc: "推送到企业微信群 Webhook", placeholder: "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=..." },
  { key: "slack", name: "Slack Webhook", desc: "推送到 Slack 频道", placeholder: "https://hooks.slack.com/services/..." },
] as const;

type BotKey = (typeof BOTS)[number]["key"];

export function RobotManageContent() {
  const [webhooks, updateWebhooks, savedAt] = usePersistedPrefs<Record<BotKey, string>>(
    "lqedu_notify_robot_webhooks",
    { feishu: "", dingtalk: "", wecom: "", slack: "" }
  );
  const [editingKey, setEditingKey] = useState<BotKey | null>(null);
  const [draftUrl, setDraftUrl] = useState("");
  const [urlError, setUrlError] = useState<string | null>(null);

  const startEdit = (key: BotKey) => {
    setEditingKey(key);
    setDraftUrl(webhooks[key] || "");
    setUrlError(null);
  };

  const handleSave = (key: BotKey) => {
    const trimmed = draftUrl.trim();
    if (trimmed && !/^https?:\/\/.+/.test(trimmed)) {
      setUrlError("请输入有效的 http:// 或 https:// Webhook 地址。");
      return;
    }
    updateWebhooks((prev) => ({ ...prev, [key]: trimmed }));
    setEditingKey(null);
    setUrlError(null);
  };

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <Bot className="size-5 text-muted-foreground" />
          <h1 className="text-lg font-semibold">机器人接收管理</h1>
        </div>
        {savedAt && (
          <span className="flex items-center gap-1 text-xs text-emerald-600 dark:text-emerald-400">
            <CheckCircle2 className="size-3.5" /> 配置已保存 ({savedAt})
          </span>
        )}
      </div>
      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">机器人接收管理</p>
            <p className="mt-0.5 text-xs text-muted-foreground">
              配置个人群机器人 Webhook 地址；全局平台级飞书/SMTP 告警渠道由基座控制台（Console）统一维护。
            </p>
          </div>
          {BOTS.map((bot) => {
            const current = webhooks[bot.key];
            const isEditing = editingKey === bot.key;
            return (
              <div key={bot.key} className="border-t px-5 py-3.5">
                <div className="flex items-center justify-between gap-3">
                  <div className="flex items-center gap-3">
                    <div className="flex size-8 items-center justify-center rounded-lg bg-muted">
                      <Bot className="size-4 text-muted-foreground" />
                    </div>
                    <div>
                      <div className="flex items-center gap-2">
                        <p className="text-sm font-medium">{bot.name}</p>
                        {current && (
                          <Badge variant="default" className="h-4 px-1.5 text-[10px]">
                            已配置
                          </Badge>
                        )}
                      </div>
                      <p className="text-xs text-muted-foreground">{bot.desc}</p>
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    {current && !isEditing && (
                      <Button
                        variant="ghost"
                        size="sm"
                        className="h-7 px-2 text-xs text-destructive hover:text-destructive"
                        onClick={() => updateWebhooks((prev) => ({ ...prev, [bot.key]: "" }))}
                      >
                        <Trash2 className="size-3.5" />
                      </Button>
                    )}
                    <Button
                      variant="outline"
                      size="sm"
                      className="h-7 text-xs"
                      onClick={() => (isEditing ? setEditingKey(null) : startEdit(bot.key))}
                    >
                      {isEditing ? "取消" : current ? "编辑" : "配置"}
                    </Button>
                  </div>
                </div>

                {isEditing && (
                  <div className="mt-3 space-y-2 pl-11">
                    <div className="flex gap-2">
                      <Input
                        value={draftUrl}
                        onChange={(e) => setDraftUrl(e.target.value)}
                        placeholder={bot.placeholder}
                        className="h-8 text-xs"
                      />
                      <Button size="sm" className="h-8 text-xs" onClick={() => handleSave(bot.key)}>
                        保存
                      </Button>
                    </div>
                    {urlError && <p className="text-xs text-destructive">{urlError}</p>}
                  </div>
                )}
              </div>
            );
          })}
        </CardContent>
      </Card>
    </div>
  );
}
