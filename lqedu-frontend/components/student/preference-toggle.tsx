"use client";

import { cn } from "@/lib/utils";

/**
 * 偏好开关（受控组件）。
 *
 * <p>原先「通知 4 页」与「设置页」各有一份自己的开关实现（大小还不一致），
 * 这里统一成一个受控组件：状态由调用方（偏好 hook）提供，组件本身不持状态，
 * 因此不存在「点了开关但没落库」的情况。
 *
 * @param size sm 用于列表行（默认），md 用于设置页卡片
 */
export function PreferenceToggle({
  checked,
  disabled = false,
  label,
  size = "sm",
  onChange,
}: {
  checked: boolean;
  disabled?: boolean;
  label: string;
  size?: "sm" | "md";
  onChange: (next: boolean) => void;
}) {
  const isMedium = size === "md";
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      onClick={() => onChange(!checked)}
      className={cn(
        "relative inline-flex shrink-0 items-center rounded-full border-2 border-transparent transition-colors",
        isMedium ? "h-6 w-11" : "h-5 w-9",
        checked ? "bg-primary" : "bg-muted-foreground/20",
        disabled && "cursor-not-allowed opacity-50",
      )}
    >
      <span
        className={cn(
          "pointer-events-none inline-block rounded-full bg-white shadow-sm transition-transform",
          isMedium ? "size-5" : "size-4",
          checked ? (isMedium ? "translate-x-5" : "translate-x-4") : "translate-x-0",
        )}
      />
    </button>
  );
}
