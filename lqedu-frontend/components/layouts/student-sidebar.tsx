"use client";
import { Home, BookOpen, FlaskConical, Brain, ClipboardCheck, Trophy, User, FileText, Calendar, LayoutGrid } from "lucide-react";
import { ConsoleSidebar } from "./console-sidebar";
import { getTranslations } from "@/lib/static-translations";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { getDisplayName, getActiveIdentityOption } from "@/lib/auth/user-display";

const NAV_ITEMS = [
  { key: "home", href: "/student/dashboard", icon: Home, labelKey: "nav.home" },
  { key: "courses", href: "/student/courses", icon: BookOpen, labelKey: "nav.courses" },
  { key: "lab", href: "/student/lab", icon: FlaskConical, labelKey: "nav.lab" },
  { key: "ai", href: "/student/ai", icon: Brain, labelKey: "nav.ai" },
  { key: "exam", href: "/student/exam", icon: ClipboardCheck, labelKey: "nav.exam" },
  { key: "competition", href: "/student/competition", icon: Trophy, labelKey: "nav.competition" },
] as const;

const SECONDARY_ITEMS = [
  { key: "profile", href: "/student/profile", icon: User, labelKey: "nav.profile" },
  { key: "applications", href: "/student/applications", icon: FileText, labelKey: "nav.applications" },
  { key: "schedule", href: "/student/schedule", icon: Calendar, labelKey: "nav.schedule" },
  { key: "apps", href: "/student/apps", icon: LayoutGrid, labelKey: "nav.apps" },
] as const;

export function StudentSidebar({ className, identity }: { className?: string; identity: AuthenticatedIdentity | null }) {
const t = getTranslations("Student");
const active = getActiveIdentityOption(identity);
return <ConsoleSidebar items={[...NAV_ITEMS, ...SECONDARY_ITEMS]} translate={t} brand="立德启 AI" role={t("nav.home")} className={className} profile={{ name: getDisplayName(identity), image: identity?.profile?.avatarUrl ?? undefined, description: active?.identityNumber || t("nav.noIdentityNumber") }} />;
}
