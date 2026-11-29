"use client";

import { useState } from "react";
import { Settings } from "lucide-react";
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

export function ReceiveManageContent() {
  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Settings className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">消息接收管理</h1>
      </div>
      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">消息接收管理</p>
            <p className="text-xs text-muted-foreground mt-0.5">管理您接收消息的渠道和方式，确保重要信息不遗漏。</p>
          </div>
          {[
            { label: "站内消息", desc: "通过平台内部消息中心接收", enabled: true },
            { label: "邮件通知", desc: "将重要消息同步发送到邮箱", enabled: false },
            { label: "短信通知", desc: "紧急消息通过短信提醒", enabled: false },
            { label: "企业微信", desc: "同步推送到企业微信", enabled: false },
          ].map((item, i) => (
            <div key={i} className="flex items-center justify-between border-t px-5 py-3.5">
              <div>
                <p className="text-sm font-medium">{item.label}</p>
                <p className="text-xs text-muted-foreground">{item.desc}</p>
              </div>
              <MiniToggle defaultOn={item.enabled} />
            </div>
          ))}
        </CardContent>
      </Card>
    </div>
  );
}
