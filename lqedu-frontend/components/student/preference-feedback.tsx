"use client";

import { AlertCircle, Info, Loader2 } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

/**
 * 偏好相关页面的公共状态块：加载中 / 失败重试 / 保存中 / 「未接入」声明。
 *
 * <p>四种状态在 5 个页面重复出现，集中一处以保证文案与视觉一致，
 * 也保证「未接入」永远渲染成带 `未接入` 徽标的独立区块，不会被当成正常业务数据。
 *
 * <p>文案由调用方传入（这些页面暂无 i18n，第 8 期统一收尾）。
 */

export function PreferenceLoading({ label }: { label: string }) {
  return (
    <div className="flex items-center gap-2 px-5 py-6 text-sm text-muted-foreground">
      <Loader2 className="size-4 animate-spin" />
      <span>{label}</span>
    </div>
  );
}

export function PreferenceError({
  message,
  retryLabel,
  onRetry,
}: {
  message: string;
  retryLabel: string;
  onRetry: () => void;
}) {
  return (
    <div className="flex flex-col gap-3 px-5 py-6">
      <div className="flex items-start gap-2 text-sm text-destructive">
        <AlertCircle className="mt-0.5 size-4 shrink-0" />
        <span>{message}</span>
      </div>
      <Button variant="outline" size="sm" className="self-start" onClick={onRetry}>
        {retryLabel}
      </Button>
    </div>
  );
}

export function SavingHint({ saving, label }: { saving: boolean; label: string }) {
  if (!saving) {
    return null;
  }
  return (
    <span className="inline-flex items-center gap-1.5 text-xs text-muted-foreground">
      <Loader2 className="size-3 animate-spin" />
      {label}
    </span>
  );
}

/**
 * 「未接入」区块。
 *
 * <p>内容是后端 {@code notIntegrated} 字段的原文，不做前端改写 ——
 * 能力缺口必须由后端声明、前端原样呈现，避免前端凭印象写死。
 */
export function NotIntegratedNote({
  items,
  badgeLabel,
  title,
}: {
  items: string[];
  badgeLabel: string;
  title: string;
}) {
  if (items.length === 0) {
    return null;
  }
  return (
    <div className="rounded-lg border border-dashed px-4 py-3">
      <div className="flex items-center gap-2">
        <Info className="size-4 shrink-0 text-muted-foreground" />
        <p className="text-sm font-medium">{title}</p>
        <Badge variant="outline" className="ml-auto shrink-0 text-[11px]">
          {badgeLabel}
        </Badge>
      </div>
      <ul className="mt-2 space-y-1">
        {items.map((item) => (
          <li key={item} className="text-xs leading-relaxed text-muted-foreground">
            · {item}
          </li>
        ))}
      </ul>
    </div>
  );
}
