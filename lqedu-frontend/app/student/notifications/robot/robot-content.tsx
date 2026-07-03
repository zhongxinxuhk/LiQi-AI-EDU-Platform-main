"use client";

import { Bot } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";

export function RobotManageContent() {
  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Bot className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">机器人接收管理</h1>
      </div>
      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">机器人接收管理</p>
            <p className="text-xs text-muted-foreground mt-0.5">配置机器人渠道，将消息推送到第三方平台。</p>
          </div>
          {[
            { name: "钉钉机器人", desc: "推送到钉钉群组" },
            { name: "企业微信机器人", desc: "推送到企业微信群" },
            { name: "飞书机器人", desc: "推送到飞书群组" },
            { name: "Slack Webhook", desc: "推送到 Slack 频道" },
          ].map((bot, i) => (
            <div key={i} className="flex items-center justify-between border-t px-5 py-3.5">
              <div className="flex items-center gap-3">
                <div className="flex size-8 items-center justify-center rounded-lg bg-muted">
                  <Bot className="size-4 text-muted-foreground" />
                </div>
                <div>
                  <p className="text-sm font-medium">{bot.name}</p>
                  <p className="text-xs text-muted-foreground">{bot.desc}</p>
                </div>
              </div>
              <Button variant="outline" size="sm" className="h-7 text-xs">配置</Button>
            </div>
          ))}
        </CardContent>
      </Card>
    </div>
  );
}
