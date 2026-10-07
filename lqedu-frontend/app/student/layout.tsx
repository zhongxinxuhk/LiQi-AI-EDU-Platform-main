import { StudentShell } from "@/components/layouts/student-shell";
import { getCurrentIdentity, redirectToLoginAfterUserRemoved, requireIdentityRole, UserNotFoundError } from "@/lib/auth/current-user";

type Props = {
  children: React.ReactNode;
};

export default async function StudentLayout({ children }: Props) {
  let identity;
  try {
    identity = await getCurrentIdentity();
  } catch (error) {
    if (error instanceof UserNotFoundError) {
      // 不能在此直接 deleteSession()（RSC 渲染期写 cookie 会 500），见该函数注释
      redirectToLoginAfterUserRemoved();
    }
    throw error;
  }
  requireIdentityRole(identity, "student");
  return (
    <StudentShell identity={identity}>{children}</StudentShell>
  );
}
