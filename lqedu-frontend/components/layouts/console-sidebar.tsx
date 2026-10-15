"use client";
import { Avatar, Button, Layout, Menu, type MenuProps } from "antd";
import { GraduationCap, PanelLeftClose, PanelLeftOpen, type LucideIcon } from "lucide-react";
import { useState, type ReactNode } from "react";
import { Link, usePathname } from "@/lib/navigation";
import { cn } from "@/lib/utils";
export type ConsoleNavItem = { key: string; icon?: LucideIcon; labelKey: string; href?: string; children?: readonly ConsoleNavItem[] };
export function ConsoleSidebar({ items, translate, brand, role, className, profile }: {
  items: readonly ConsoleNavItem[]; translate: (key: string) => string; brand: string; role: string; className?: string;
  profile?: { name: string; image?: string; description: ReactNode };
}) {
  const pathname = usePathname().replace(/^\/(zh|en)/, "");
  const [collapsed, setCollapsed] = useState(false);
  const routes = items.flatMap(i => i.children ?? [i]).filter(i => i.href);
  const selected = routes.filter(i => pathname === i.href || pathname.startsWith(i.href + "/")).sort((a,b) => b.href!.length-a.href!.length)[0];
  const parent = items.find(i => i.children?.some(c => c.key === selected?.key));
  const [userOpen, setUserOpen] = useState<string[] | null>(null);
  const mapItems = (nodes: readonly ConsoleNavItem[]): MenuProps["items"] => nodes.map(item => ({
    key: item.key, icon: item.icon ? <item.icon size={18} /> : undefined,
    label: item.href ? <Link href={item.href}>{translate(item.labelKey)}</Link> : translate(item.labelKey),
    children: item.children ? mapItems(item.children) : undefined,
  }));
  return <Layout.Sider width={232} collapsedWidth={64} collapsed={collapsed} breakpoint="lg" onBreakpoint={setCollapsed}
    theme="light" className={cn("platform-sidebar", className)}>
    <div className="platform-brand"><GraduationCap size={27} color="#1677ff" />{!collapsed && <div><strong>{brand}</strong><small>{role}</small></div>}</div>
    {profile && <div className="platform-profile"><Avatar src={profile.image} size={collapsed ? 32 : 40}>{profile.name.slice(0,1)}</Avatar>
      {!collapsed && <div><strong>{profile.name}</strong><small>{profile.description}</small></div>}</div>}
    <nav aria-label={role} className="platform-sidebar-navigation"><Menu mode="inline" selectedKeys={selected ? [selected.key] : []}
      openKeys={collapsed ? undefined : userOpen ?? (parent ? [parent.key] : [])} onOpenChange={setUserOpen} items={mapItems(items)} /></nav>
    <Button type="text" block className="platform-collapse" aria-label={translate(collapsed ? "nav.expandSidebar" : "nav.collapseSidebar")}
      icon={collapsed ? <PanelLeftOpen size={18}/> : <PanelLeftClose size={18}/>} onClick={() => setCollapsed(!collapsed)}>
      {!collapsed && translate("nav.collapseSidebar")}
    </Button>
  </Layout.Sider>;
}
