"use client";
import { Button as AntButton, type ButtonProps as AntButtonProps } from "antd";
import type { ComponentProps } from "react";
import { cn } from "@/lib/utils";

type Variant = "default" | "outline" | "secondary" | "ghost" | "destructive" | "link";
type Size = "default" | "xs" | "sm" | "lg" | "icon" | "icon-xs" | "icon-sm" | "icon-lg";
type Props = Omit<ComponentProps<"button">, "color"> & { variant?: Variant; size?: Size };
/** 保留业务调用签名，交互、焦点、禁用和视觉由 Ant Design Button 实现。 */
export function Button({ variant = "default", size = "default", type = "button", className, ref, ...props }: Props) {
  const antType: AntButtonProps["type"] = variant === "default" ? "primary" : variant === "ghost" ? "text" : variant === "link" ? "link" : "default";
  return <AntButton {...props} ref={ref} htmlType={type} type={antType} danger={variant === "destructive"}
    size={size === "lg" || size === "icon-lg" ? "large" : ["xs", "sm", "icon-xs", "icon-sm"].includes(size) ? "small" : "middle"}
    data-slot="button" className={cn(size.startsWith("icon") && "platform-icon-button", className)} />;
}
