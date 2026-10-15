"use client";
import type { ComponentProps } from "react";
import { cn } from "@/lib/utils";
/** Ant Design 无 ScrollArea；使用原生可键盘滚动区域。 */
export function ScrollArea({ className, ...props }: ComponentProps<"div">) {
  return <div data-slot="scroll-area" tabIndex={0} className={cn("overflow-auto", className)} {...props} />;
}
