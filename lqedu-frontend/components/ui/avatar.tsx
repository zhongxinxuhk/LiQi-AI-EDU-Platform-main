"use client";
import { Avatar as AntAvatar, type AvatarProps } from "antd";
import { Children, isValidElement, type ComponentProps, type ReactElement } from "react";
type ChildProps = { src?: string; alt?: string; children?: React.ReactNode; className?: string };
export function Avatar({ children, size = "default", className, ...props }: Omit<AvatarProps, "size"> & { size?: "default" | "sm" | "lg" }) {
  const elements = Children.toArray(children).filter(isValidElement) as ReactElement<ChildProps>[];
  const image = elements.find(e => e.type === AvatarImage);
  const fallback = elements.find(e => e.type === AvatarFallback);
  return <AntAvatar {...props} className={className} data-slot="avatar" src={image?.props.src || undefined} alt={image?.props.alt}
    size={size === "lg" ? 40 : size === "sm" ? 24 : 32}>{fallback?.props.children}</AntAvatar>;
}
export function AvatarImage(props: ComponentProps<"img">) { return props.alt ? <span>{props.alt}</span> : null; }
export function AvatarFallback({ children }: ComponentProps<"span">) { return <>{children}</>; }
