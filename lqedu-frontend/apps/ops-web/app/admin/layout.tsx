import { redirect } from "next/navigation";
import { AdminSidebar } from "@/components/layouts/admin-sidebar";
import { AdminHeader } from "@/components/layouts/admin-header";
import { PageTransition } from "@/components/navigation/page-transition";
import { LicenseAttribution } from "@/components/legal/license-attribution";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";

type Props = {
  children: React.ReactNode;
};

export default async function AdminLayout({ children }: Props) {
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
      <AdminSidebar />
      <div className="flex flex-1 flex-col overflow-hidden">
        <AdminHeader identity={identity} />
        {/* 修复：原className 同时挂 console-main 与 student-main，
            后者带暖黄底色 oklch(0.985 0.006 73)，与控制台灰底冲突。
            此处只保留 console-main，颜色由 tokens.css 统一接管。 */}
        <main className="console-main flex-1 overflow-auto p-5">
          <PageTransition>{children}</PageTransition>
        </main>
        <LicenseAttribution />
      </div>
    </div>
  );
}
