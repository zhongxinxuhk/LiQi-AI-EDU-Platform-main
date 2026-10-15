"use client";
import { Tag } from "antd";
import type { ComponentProps } from "react";
type Props = ComponentProps<"span"> & { variant?: "default" | "secondary" | "destructive" | "outline" | "ghost" | "link" };
export function Badge({ variant = "default", ...props }: Props) {
  return <Tag {...props} data-slot="badge" color={variant === "destructive" ? "error" : variant === "default" ? "blue" : undefined} />;
}
