import { redirect } from "next/navigation";
import { setRequestLocale } from "next-intl/server";
import { RoleSelection } from "@/components/auth/role-selection";
import { activateSessionRole, getSession } from "@/lib/session";
import type { UserRole } from "@/shared/types/auth";

type Props = {
  params: Promise<{ locale: string }>;
};

type SelectableRole = Extract<UserRole, "student" | "teacher" | "admin">;

const ROLE_DASHBOARD: Record<SelectableRole, string> = {
  student: "/student/dashboard",
  teacher: "/teacher/dashboard",
  admin: "/admin/dashboard",
};

export default async function RoleSelectionPage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);

  const session = await getSession();
  if (!session) {
    redirect("/login");
  }

  if (session.role && isSelectableRole(session.role)) {
    redirect(ROLE_DASHBOARD[session.role]);
  }

  const roles = session.roles.filter(isSelectableRole);
  if (roles.length === 0) {
    redirect("/login");
  }

  if (roles.length === 1) {
    await activateSessionRole(roles[0]);
    redirect(ROLE_DASHBOARD[roles[0]]);
  }

  return <RoleSelection roles={roles} />;
}

function isSelectableRole(role: UserRole | null): role is SelectableRole {
  return role === "student" || role === "teacher" || role === "admin";
}
