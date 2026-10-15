"use client";
import { Card as AntCard } from "antd";
import type { ComponentProps } from "react";
import { cn } from "@/lib/utils";
export function Card({ className, size = "default", children, ...props }: ComponentProps<"div"> & { size?: "default" | "sm" }) {
  return <AntCard {...props} size={size === "sm" ? "small" : "default"} data-slot="card" className={cn("platform-card", className)}
    styles={{ body: { padding: 0, display: "flex", flexDirection: "column", gap: 16 } }}>{children}</AntCard>;
}
export function CardHeader({ className, ...props }: ComponentProps<"div">) {
  return <div data-slot="card-header" className={cn("grid items-start gap-1 px-5 pt-5 has-data-[slot=card-action]:grid-cols-[1fr_auto]", className)} {...props} />;
}
export function CardTitle({ className, ...props }: ComponentProps<"div">) {
  return <div data-slot="card-title" className={cn("text-base font-semibold", className)} {...props} />;
}
export function CardDescription({ className, ...props }: ComponentProps<"div">) {
  return <div data-slot="card-description" className={cn("text-sm text-muted-foreground", className)} {...props} />;
}
export function CardAction({ className, ...props }: ComponentProps<"div">) {
  return <div data-slot="card-action" className={cn("col-start-2 row-span-2 row-start-1 justify-self-end", className)} {...props} />;
}
export function CardContent({ className, ...props }: ComponentProps<"div">) {
  return <div data-slot="card-content" className={cn("px-5 pb-5 first:pt-5", className)} {...props} />;
}
export function CardFooter({ className, ...props }: ComponentProps<"div">) {
  return <div data-slot="card-footer" className={cn("flex items-center border-t px-5 py-3", className)} {...props} />;
}
