import { StudentShell } from "@/components/layouts/student-shell";

type Props = {
  children: React.ReactNode;
};

export default function StudentLayout({ children }: Props) {
  return (
    <StudentShell>{children}</StudentShell>
  );
}
