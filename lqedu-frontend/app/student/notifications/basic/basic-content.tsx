"use client";

import { useState } from "react";
import { Filter } from "lucide-react";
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

export function BasicManageContent() {
  return (
    <div className="space-y-6">
      <div className="flex items-center gap-2">
        <Filter className="size-5 text-muted-foreground" />
        <h1 className="text-lg font-semibold">基本接收管理</h1>
      </div>
      <Card>
        <CardContent className="space-y-1 p-0">
          <div className="px-5 py-4">
            <p className="text-sm font-medium">基本接收管理</p>
            <p className="text-xs text-muted-foreground mt-0.5">选择您希望接收的消息类型。</p>
          </div>
          {[
            { label: "课程通知", desc: "课程更新、新作业、考试安排", on: true },
            { label: "实验通知", desc: "实验环境就绪、截止提醒、评分完成", on: true },
            { label: "系统通知", desc: "平台维护、功能更新、安全提醒", on: true },
            { label: "审批通知", desc: "资源申请、环境续期等审批结果", on: true },
            { label: "竞赛通知", desc: "竞赛报名、赛程更新、成绩公布", on: false },
            { label: "成绩通知", desc: "考试成绩发布、作业评分", on: true },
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
