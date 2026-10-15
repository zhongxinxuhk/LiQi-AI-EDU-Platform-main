"use client";
import { Drawer } from "antd";
import { createContext, useContext, useEffect, useId, type ComponentProps, type ReactNode } from "react";
const Context = createContext<{ open: boolean; setOpen: (open: boolean) => void; titleId: string }>({ open: false, setOpen: () => {}, titleId: "" });

/** antd 的可被 Esc 关闭的浮层根节点（均由同一 Trigger 渲染，关闭瞬间会带上 pointer-events: none）。 */
const ANTD_POPUP_SELECTOR = [".ant-dropdown", ".ant-select-dropdown", ".ant-cascader-dropdown", ".ant-picker-dropdown", ".ant-mentions-dropdown"].join(",");

/** 是否真有内层浮层处于「已打开」状态——离场动画中的旧弹层不算（它以 pointer-events: none 标记）。 */
function hasOpenAntdPopup() {
  return [...document.querySelectorAll<HTMLElement>(ANTD_POPUP_SELECTOR)]
    .some(node => node.getClientRects().length > 0 && getComputedStyle(node).pointerEvents !== "none");
}

export function Sheet({ open, onOpenChange, children }: { open: boolean; onOpenChange: (open: boolean) => void; children: ReactNode }) {
  const titleId = useId();
  return <Context.Provider value={{ open, setOpen: onOpenChange, titleId }}>{children}</Context.Provider>;
}
export function SheetContent({ children, className, side = "right", showCloseButton = true }: {
  children: ReactNode; className?: string; side?: "left" | "right" | "top" | "bottom"; showCloseButton?: boolean;
}) {
  const ctx = useContext(Context);
  const { open, setOpen } = ctx;
  // antd 的 Esc 关闭依赖 @rc-component/portal 的全局栈且只让「栈顶」响应：从下拉菜单点开抽屉时，
  // 下拉弹层在离场动画期间仍留在栈里，紧随其后的第一次 Esc 会被它吃掉，抽屉不动（实测第一次失效、第二次才关）。
  // 这里按抽屉契约补一次兜底（document 冒泡早于 window，故先于 antd 自身处理）；
  // 若确有内层浮层打开，则让内层先关，不越权。
  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== "Escape" || event.defaultPrevented || hasOpenAntdPopup()) return;
      setOpen(false);
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [open, setOpen]);
  return <Drawer open={open} onClose={() => setOpen(false)} placement={side} closable={showCloseButton}
    size={480} aria-labelledby={ctx.titleId} className={className} styles={{ body: { padding: 0 } }}>{children}</Drawer>;
}
export function SheetHeader(props: ComponentProps<"div">) { return <div {...props} />; }
export function SheetFooter(props: ComponentProps<"div">) { return <div {...props} />; }
export function SheetTitle(props: ComponentProps<"h2">) { const { titleId } = useContext(Context); return <h2 id={titleId} {...props} />; }
export function SheetDescription(props: ComponentProps<"p">) { return <p {...props} />; }
