import { TeacherSidebar } from "@/components/layouts/teacher-sidebar";
import { TeacherHeader } from "@/components/layouts/teacher-header";
import { PageTransition } from "@/components/navigation/page-transition";
import { getCurrentIdentity } from "@/lib/auth/current-user";

type Props = {
  children: React.ReactNode;
};

export default async function TeacherLayout({ children }: Props) {
  const identity = await getCurrentIdentity();
  return (
    <div className="flex h-dvh overflow-hidden">
      <TeacherSidebar />
      <div className="flex flex-1 flex-col overflow-hidden">
        <TeacherHeader identity={identity} />
        <main className="student-main flex-1 overflow-auto p-6">
          <PageTransition>{children}</PageTransition>
        </main>
      </div>
    </div>
  );
}
