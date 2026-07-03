"use client";

import { useState } from "react";
import { Volume2 } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";

function MiniToggle({ defaultOn }: { defaultOn: boolean }) {
  const [on, setOn] = useState(defaultOn);
  return (
    <button
      onClick={() => setOn(!on)}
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
  );
}

export function VoiceManageContent() {
  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Volume2 className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">语音接收管理</h1>
      </div>
      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">语音接收管理</p>
            <p className="text-xs text-muted-foreground mt-0.5">开启语音通知后，重要消息将通过语音播报提醒。</p>
          </div>
          {[
            { label: "语音通知", desc: "接收消息时播放语音提示", on: false },
            { label: "免打扰时段", desc: "22:00 - 08:00 不播放语音", on: true },
            { label: "仅紧急消息", desc: "只对审批和系统紧急消息语音播报", on: false },
          ].map((item, i) => (
            <div key={i} className="flex items-center justify-between border-t px-5 py-3.5">
              <div>
                <p className="text-sm font-medium">{item.label}</p>
                <p className="text-xs text-muted-foreground">{item.desc}</p>
              </div>
              <MiniToggle defaultOn={item.on} />
            </div>
          ))}
        </CardContent>
      </Card>
    </div>
  );
}
