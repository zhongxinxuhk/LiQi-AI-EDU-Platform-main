import { redirect } from "next/navigation";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";
import { getDisplayName } from "@/lib/auth/user-display";
import { OrgOnboardingContent } from "@/components/onboarding/org-onboarding-content";

export default async function OnboardingPage() {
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

  if (!identity) {
    redirect("/login?next=/onboarding");
  }

  return <OrgOnboardingContent displayName={getDisplayName(identity)} />;
}
