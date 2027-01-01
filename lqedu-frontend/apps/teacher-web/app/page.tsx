import { Suspense } from "react";
import { UniversityLogin } from "@/components/auth/university-login";
import { getPortalBranding } from "@/lib/portal-config";

export default function RootLoginPage() {
  const branding = getPortalBranding();
  return (
    <Suspense fallback={null}>
      <UniversityLogin
        title={branding.loginTitle}
        subtitle={branding.loginSubtitle}
        accountPlaceholder={branding.accountPlaceholder}
        portalRole={branding.role === "all" ? "student" : branding.role}
        brandHeadline={branding.brandHeadline}
        brandDesc={branding.brandDesc}
        allowRegister={branding.allowRegister}
        defaultView="account"
      />
    </Suspense>
  );
}
