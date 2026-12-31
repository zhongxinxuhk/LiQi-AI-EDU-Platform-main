"use client";

import { Settings, CheckCircle2 } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import { usePersistedPrefs } from "@/lib/student-notification-prefs";

const CHANNELS = [
  { key: "inApp", label: "站内消息", desc: "通过平台内部消息中心接收" },
  { key: "email", label: "邮件通知", desc: "将重要消息同步发送到绑定邮箱" },
  { key: "feishu", label: "飞书消息", desc: "同步推送到已绑定的飞书组织账号" },
  { key: "browser", label: "浏览器提醒", desc: "在浏览器标签页显示实时未读提醒" },
] as const;

export function ReceiveManageContent() {
  const [prefs, updatePrefs, savedAt] = usePersistedPrefs("lqedu_notify_receive_prefs", {
    inApp: true,
    email: false,
    feishu: false,
    browser: true,
  });

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <Settings className="size-5 text-muted-foreground" />
          <h1 className="text-lg font-semibold">消息接收管理</h1>
        </div>
        {savedAt && (
          <span className="flex items-center gap-1 text-xs text-emerald-600 dark:text-emerald-400">
            <CheckCircle2 className="size-3.5" /> 已自动保存 ({savedAt})
          </span>
        )}
      </div>
      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">消息接收管理</p>
            <p className="mt-0.5 text-xs text-muted-foreground">管理您接收消息的渠道和方式，确保重要信息不遗漏。</p>
          </div>
          {CHANNELS.map((item) => {
            const on = prefs[item.key];
            return (
              <div key={item.key} className="flex items-center justify-between border-t px-5 py-3.5">
                <div>
                  <p className="text-sm font-medium">{item.label}</p>
                  <p className="text-xs text-muted-foreground">{item.desc}</p>
                </div>
                <button
                  onClick={() => updatePrefs((prev) => ({ ...prev, [item.key]: !prev[item.key] }))}
                  className={cn(
                    "relative inline-flex h-5 w-9 shrink-0 cursor-pointer items-center rounded-full border-2 border-transparent transition-colors",
                    on ? "bg-primary" : "bg-muted-foreground/20"
                  )}
                  role="switch"
                  aria-checked={on}
                >
                  <span
                    className={cn(
                      "pointer-events-none inline-block size-4 rounded-full bg-white shadow-sm transition-transform",
                      on ? "translate-x-4" : "translate-x-0"
                    )}
                  />
                </button>
              </div>
            );
          })}
        </CardContent>
      </Card>
    </div>
  );
}
