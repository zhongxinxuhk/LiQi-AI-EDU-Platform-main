"use client";
import { LayoutDashboard, Users, BookOpen, FlaskConical, Server, Activity, Shield, Cpu, Settings } from "lucide-react";
import { ConsoleSidebar } from "./console-sidebar";
import { getTranslations } from "@/lib/static-translations";

const NAV_ITEMS = [
  {
    key: "dashboard",
    icon: LayoutDashboard,
    labelKey: "nav.dashboard",
    href: "/admin/dashboard",
  },
  {
    key: "users",
    icon: Users,
    labelKey: "nav.users",
    children: [
      { key: "userList", labelKey: "nav.userList", href: "/admin/users" },
      { key: "classes", labelKey: "nav.classes", href: "/admin/classes" },
      { key: "roles", labelKey: "nav.roles", href: "/admin/users/roles" },
      { key: "applications", labelKey: "nav.applications", href: "/admin/applications" },
    ],
  },
  {
    key: "courses",
    icon: BookOpen,
    labelKey: "nav.courses",
    children: [
      { key: "courseList", labelKey: "nav.courseList", href: "/admin/courses" },
      { key: "templates", labelKey: "nav.templates", href: "/admin/courses/templates" },
    ],
  },
  {
    key: "experiments",
    icon: FlaskConical,
    labelKey: "nav.experiments",
    children: [
      { key: "expList", labelKey: "nav.expList", href: "/admin/experiments" },
      { key: "expTemplates", labelKey: "nav.expTemplates", href: "/admin/experiments/templates" },
    ],
  },
  {
    key: "resources",
    icon: Server,
    labelKey: "nav.resources",
    children: [
      { key: "compute", labelKey: "nav.compute", href: "/admin/resources/compute" },
      { key: "storage", labelKey: "nav.storage", href: "/admin/resources/storage" },
      { key: "images", labelKey: "nav.images", href: "/admin/resources/images" },
    ],
  },
  {
    key: "monitoring",
    icon: Activity,
    labelKey: "nav.monitoring",
    children: [
      { key: "realtime", labelKey: "nav.realtime", href: "/admin/monitoring" },
      { key: "alerts", labelKey: "nav.alerts", href: "/admin/monitoring/alerts" },
    ],
  },
  {
    key: "security",
    icon: Shield,
    labelKey: "nav.security",
    children: [
      { key: "audit", labelKey: "nav.audit", href: "/admin/security/audit" },
      { key: "compliance", labelKey: "nav.compliance", href: "/admin/security/compliance" },
    ],
  },
  {
    key: "aiModels",
    icon: Cpu,
    labelKey: "nav.aiModels",
    href: "/admin/ai-models",
  },
  {
    key: "settings",
    icon: Settings,
    labelKey: "nav.settings",
    href: "/admin/settings",
  },
] as const;

export function AdminSidebar({ className }: { className?: string }) {
const t = getTranslations("Admin");
return <ConsoleSidebar items={NAV_ITEMS} translate={t} brand="立德启 AI" role={t("nav.dashboard")} className={className}  />;
}
