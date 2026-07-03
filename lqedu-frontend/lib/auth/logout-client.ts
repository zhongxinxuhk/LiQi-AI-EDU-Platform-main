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
    router.replace(redirectTo);
    router.refresh?.();
  }
}
