import { AdminSidebar } from "@/components/layouts/admin-sidebar";
import { AdminHeader } from "@/components/layouts/admin-header";
import { PageTransition } from "@/components/navigation/page-transition";
import { getCurrentIdentity, redirectToLoginAfterUserRemoved, requireIdentityRole, UserNotFoundError } from "@/lib/auth/current-user";

type Props = {
  children: React.ReactNode;
};

export default async function AdminLayout({ children }: Props) {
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
  requireIdentityRole(identity, "admin");
  return (
    <div className="console-shell flex h-dvh overflow-hidden">
      <AdminSidebar />
      <div className="flex flex-1 flex-col overflow-hidden">
        <AdminHeader identity={identity} />
        <main className="console-main student-main flex-1 overflow-auto p-5">
          <PageTransition>{children}</PageTransition>
        </main>
      </div>
    </div>
  );
}
