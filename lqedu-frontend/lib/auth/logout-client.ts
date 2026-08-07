import { beginNavigationFeedback } from "@/lib/navigation-feedback";

type LogoutRouter = {
  replace: (path: string) => void;
  refresh?: () => void;
};

export async function logoutAndRedirect(router: LogoutRouter) {
  let redirectTo = "/login";

  try {
    const response = await fetch("/api/auth/logout", {
      method: "POST",
      credentials: "include",
    });
    const body = await response.json().catch(() => null) as { redirectTo?: string } | null;
    redirectTo = body?.redirectTo ?? redirectTo;
  } finally {
    beginNavigationFeedback("logout");
    router.replace(redirectTo);
    router.refresh?.();
  }
}
