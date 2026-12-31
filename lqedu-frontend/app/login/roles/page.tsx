import { redirect } from "next/navigation";
import { RoleSelection } from "@/components/auth/role-selection";
import { activateSessionRole, getSession } from "@/lib/session";
import type { UserRole } from "@/shared/types/auth";

type SelectableRole = Extract<UserRole, "student" | "teacher" | "admin">;

export default async function RoleSelectionPage() {

  const session = await getSession();
  if (!session) {
    redirect("/login");
  }

  if (session.role && isSelectableRole(session.role)) {
    return <RoleSelection roles={[session.role]} autoRedirectRole={session.role} />;
  }

  const roles = session.roles.filter(isSelectableRole);
  if (roles.length === 0) {
    redirect("/onboarding");
  }

  if (roles.length === 1) {
    await activateSessionRole(roles[0]);
    return <RoleSelection roles={roles} autoRedirectRole={roles[0]} />;
  }

  return <RoleSelection roles={roles} />;
}

function isSelectableRole(role: UserRole | null): role is SelectableRole {
  return role === "student" || role === "teacher" || role === "admin";
}
