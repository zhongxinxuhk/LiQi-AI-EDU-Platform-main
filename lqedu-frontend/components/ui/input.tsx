"use client";
import { Input as AntInput } from "antd";
import type { ComponentProps } from "react";
/** 保留原生 input ref，避免上传/聚焦调用者依赖 Ant InputRef。 */
export function Input({ ref, size, ...props }: ComponentProps<"input">) {
  return <AntInput {...props} data-slot="input" htmlSize={size} ref={instance => {
    const input = instance?.input ?? null;
    if (typeof ref === "function") ref(input);
    else if (ref) ref.current = input;
  }} />;
}
