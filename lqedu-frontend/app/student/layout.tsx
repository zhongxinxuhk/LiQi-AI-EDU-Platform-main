import { redirect } from "next/navigation";
import { StudentShell } from "@/components/layouts/student-shell";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";

type Props = {
  children: React.ReactNode;
};

export default async function StudentLayout({ children }: Props) {
  let identity;
  try {
    identity = await getCurrentIdentity();
  } catch (error) {
    if (error instanceof UserNotFoundError) {
      await deleteSession();
      redirect("/login");
    }
    throw error;
  }
  return (
    <StudentShell identity={identity}>{children}</StudentShell>
  );
}
