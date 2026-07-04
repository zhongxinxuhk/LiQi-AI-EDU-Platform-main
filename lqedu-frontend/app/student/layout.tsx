import { StudentShell } from "@/components/layouts/student-shell";
import { getCurrentIdentity } from "@/lib/auth/current-user";

type Props = {
  children: React.ReactNode;
};

export default async function StudentLayout({ children }: Props) {
  const identity = await getCurrentIdentity();
  return (
    <StudentShell identity={identity}>{children}</StudentShell>
  );
}
