type LogoutRouter = {
  replace: (path: string) => void;
  refresh?: () => void;
};

export async function logoutAndRedirect(router: LogoutRouter) {
  try {
    await fetch("/api/auth/logout", {
      method: "POST",
      credentials: "include",
    });
  } finally {
    router.replace("/login");
    router.refresh?.();
  }
}
