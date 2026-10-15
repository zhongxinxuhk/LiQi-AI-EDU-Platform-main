"use client";
import { Divider } from "antd";
import type { ComponentProps } from "react";
export function Separator({ orientation = "horizontal", ...props }: ComponentProps<"div"> & { orientation?: "horizontal" | "vertical" }) {
  return <Divider {...props} type={orientation} data-slot="separator" style={{ margin: orientation === "horizontal" ? "12px 0" : undefined, ...props.style }} />;
}
