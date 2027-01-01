"use client";

import { Volume2, CheckCircle2 } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import { usePersistedPrefs } from "@/lib/student-notification-prefs";

const ITEMS = [
  { key: "enabled", label: "语音通知", desc: "接收消息时播放浏览器语音提示" },
  { key: "quietHours", label: "免打扰时段", desc: "22:00 - 08:00 自动静音" },
  { key: "urgentOnly", label: "仅紧急消息", desc: "只对异常与安全告警消息进行语音播报" },
] as const;

export function VoiceManageContent() {
  const [prefs, updatePrefs, savedAt] = usePersistedPrefs("lqedu_notify_voice_prefs", {
    enabled: false,
    quietHours: true,
    urgentOnly: false,
  });

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <Volume2 className="size-5 text-muted-foreground" />
          <h1 className="text-lg font-semibold">语音接收管理</h1>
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
            <p className="text-sm font-medium">语音接收管理</p>
            <p className="mt-0.5 text-xs text-muted-foreground">开启语音通知后，重要消息将通过语音播报提醒。</p>
          </div>
          {ITEMS.map((item) => {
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
