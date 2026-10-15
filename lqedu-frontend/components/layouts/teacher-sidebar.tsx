"use client";
import { Home, Users, BookOpen, FlaskConical, BarChart3, Monitor, Brain } from "lucide-react";
import { ConsoleSidebar } from "./console-sidebar";
import { getTranslations } from "@/lib/static-translations";

const NAV_ITEMS = [
  { key: "home", href: "/teacher/dashboard", icon: Home, labelKey: "nav.home" },
  { key: "classes", href: "/teacher/classes", icon: Users, labelKey: "nav.classes" },
  { key: "courses", href: "/teacher/courses", icon: BookOpen, labelKey: "nav.courses" },
  { key: "experiments", href: "/teacher/experiments", icon: FlaskConical, labelKey: "nav.experiments" },
  { key: "exams", href: "/teacher/exams", icon: BookOpen, labelKey: "nav.exams" },
  { key: "grading", href: "/teacher/grading", icon: BarChart3, labelKey: "nav.grading" },
  { key: "monitor", href: "/teacher/monitor", icon: Monitor, labelKey: "nav.monitor" },
  { key: "aiTools", href: "/teacher/ai-tools", icon: Brain, labelKey: "nav.aiTools" },
] as const;

export function TeacherSidebar({ className }: { className?: string }) {
const t = getTranslations("Teacher");
return <ConsoleSidebar items={NAV_ITEMS} translate={t} brand="立德启 AI" role={t("nav.home")} className={className}  />;
}
