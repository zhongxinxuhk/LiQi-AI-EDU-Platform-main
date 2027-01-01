import { redirect } from "next/navigation";
import { TeacherSidebar } from "@/components/layouts/teacher-sidebar";
import { TeacherHeader } from "@/components/layouts/teacher-header";
import { PageTransition } from "@/components/navigation/page-transition";
import { LicenseAttribution } from "@/components/legal/license-attribution";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";

type Props = {
  children: React.ReactNode;
};

export default async function TeacherLayout({ children }: Props) {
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
    <div className="console-shell flex h-dvh overflow-hidden">
      <TeacherSidebar />
      <div className="flex flex-1 flex-col overflow-hidden">
        <TeacherHeader identity={identity} />
        {/* 修复：同 admin，移除冲突的 student-main 暖黄底色 */}
        <main className="console-main flex-1 overflow-auto p-5">
          <PageTransition>{children}</PageTransition>
        </main>
        <LicenseAttribution />
      </div>
    </div>
  );
}
