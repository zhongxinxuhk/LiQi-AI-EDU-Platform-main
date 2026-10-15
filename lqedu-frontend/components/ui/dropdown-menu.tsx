"use client";
import { Dropdown, type MenuProps } from "antd";
import { Children, cloneElement, isValidElement, type ComponentProps, type ReactElement, type ReactNode } from "react";
type MarkerProps = { children?: ReactNode; className?: string; onClick?: ComponentProps<"button">["onClick"]; onMouseEnter?: ComponentProps<"div">["onMouseEnter"]; onMouseLeave?: ComponentProps<"div">["onMouseLeave"]; disabled?: boolean; variant?: string; align?: "start" | "end" | "center"; sideOffset?: number };
export function DropdownMenu({ children, open, onOpenChange }: { children: ReactNode; open?: boolean; onOpenChange?: (open: boolean) => void }) {
  const parts = Children.toArray(children).filter(isValidElement) as ReactElement<MarkerProps>[];
  const trigger = parts.find(p => p.type === DropdownMenuTrigger);
  const content = parts.find(p => p.type === DropdownMenuContent);
  const entries = Children.toArray(content?.props.children).filter(isValidElement) as ReactElement<MarkerProps>[];
  const hasItems = entries.some(e => e.type === DropdownMenuItem);
  const items: MenuProps["items"] = entries.map((e, i) => e.type === DropdownMenuSeparator ? { type: "divider", key: String(i) }
    : e.type === DropdownMenuItem ? { key: String(i), label: <span className="flex items-center gap-2">{e.props.children}</span>,
      disabled: e.props.disabled, danger: e.props.variant === "destructive" || e.props.className?.includes("text-destructive"),
      onClick: ({ domEvent }) => e.props.onClick?.(domEvent as React.MouseEvent<HTMLButtonElement>) }
    : { type: "group", key: String(i), label: e });
  if (!trigger) return null;
  return <Dropdown trigger={["click"]} open={open} onOpenChange={onOpenChange} placement={content?.props.align === "start" ? "bottomLeft" : "bottomRight"}
    menu={hasItems ? { items } : undefined} popupRender={menu => <div onMouseEnter={content?.props.onMouseEnter} onMouseLeave={content?.props.onMouseLeave}>{hasItems ? menu : <div className="ant-dropdown-menu">{content?.props.children}</div>}</div>}
    classNames={{ root: content?.props.className }} autoFocus>{trigger}</Dropdown>;
}
export function DropdownMenuTrigger({ render, children, ...props }: ComponentProps<"button"> & { render?: ReactElement<ComponentProps<"button">> }) {
  return render ? cloneElement(render, { ...props, children }) : <button type="button" {...props}>{children}</button>;
}
export function DropdownMenuContent({ children }: MarkerProps) { return <>{children}</>; }
export function DropdownMenuItem({ children }: MarkerProps) { return <>{children}</>; }
export function DropdownMenuSeparator() { return null; }
export function DropdownMenuLabel({ children, ...props }: ComponentProps<"div">) { return <div {...props}>{children}</div>; }
