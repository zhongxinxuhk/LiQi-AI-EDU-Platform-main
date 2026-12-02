"use client";

import { usePathname } from "@/lib/navigation";
import { StudentSidebar } from "@/components/layouts/student-sidebar";
import { StudentHeader } from "@/components/layouts/student-header";
import { NotificationSidebar } from "@/components/layouts/notification-sidebar";
import { PageTransition } from "@/components/navigation/page-transition";
import { LicenseAttribution } from "@/components/legal/license-attribution";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";

export function StudentShell({ children, identity }: { children: React.ReactNode; identity: AuthenticatedIdentity | null }) {
  const pathname = usePathname();
  const strippedPath = pathname.replace(/^\/(zh|en)/, "");
  const isNotifications = strippedPath.startsWith("/student/notifications");
  const isWorkspace = /^\/student\/lab\/[^/]+\/workspace/.test(strippedPath);

  if (isWorkspace) {
    return (
      <div className="flex h-dvh flex-col overflow-hidden bg-background">
        <div className="min-h-0 flex-1 overflow-hidden">
          <PageTransition className="h-full">{children}</PageTransition>
        </div>
        <LicenseAttribution />
      </div>
    );
  }

  return (
    <div className="console-shell flex h-dvh overflow-hidden">
      {isNotifications ? <NotificationSidebar /> : <StudentSidebar identity={identity} />}
      <div className="flex flex-1 flex-col overflow-hidden">
        <StudentHeader identity={identity} />
        <main className="console-main student-main flex-1 overflow-auto p-5">
          <PageTransition>{children}</PageTransition>
        </main>
        <LicenseAttribution />
      </div>
    </div>
  );
}
