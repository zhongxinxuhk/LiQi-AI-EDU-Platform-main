import { AdminSidebar } from "@/components/layouts/admin-sidebar";
import { AdminHeader } from "@/components/layouts/admin-header";
import { PageTransition } from "@/components/navigation/page-transition";
import { getCurrentIdentity } from "@/lib/auth/current-user";

type Props = {
  children: React.ReactNode;
};

export default async function AdminLayout({ children }: Props) {
  const identity = await getCurrentIdentity();
  return (
    <div className="flex h-dvh overflow-hidden">
      <AdminSidebar />
      <div className="flex flex-1 flex-col overflow-hidden">
        <AdminHeader identity={identity} />
        <main className="student-main flex-1 overflow-auto p-6">
          <PageTransition>{children}</PageTransition>
        </main>
      </div>
    </div>
  );
}
