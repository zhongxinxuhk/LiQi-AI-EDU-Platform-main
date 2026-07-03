"use client";

import { usePathname } from "@/i18n/navigation";
import { StudentSidebar } from "@/components/layouts/student-sidebar";
import { StudentHeader } from "@/components/layouts/student-header";
import { NotificationSidebar } from "@/components/layouts/notification-sidebar";
import { PageTransition } from "@/components/navigation/page-transition";

export function StudentShell({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  const strippedPath = pathname.replace(/^\/(zh|en)/, "");
  const isNotifications = strippedPath.startsWith("/student/notifications");
  const isWorkspace = /^\/student\/lab\/[^/]+\/workspace/.test(strippedPath);

  if (isWorkspace) {
    return (
      <div className="h-dvh overflow-hidden bg-background">
        <PageTransition className="h-full">{children}</PageTransition>
      </div>
    );
  }

  return (
    <div className="flex h-dvh overflow-hidden">
      {isNotifications ? <NotificationSidebar /> : <StudentSidebar />}
      <div className="flex flex-1 flex-col overflow-hidden">
        <StudentHeader />
        <main className="student-main flex-1 overflow-auto p-6">
          <PageTransition>{children}</PageTransition>
        </main>
      </div>
    </div>
  );
}
