import { NextResponse, type NextRequest } from "next/server";
import { SESSION_COOKIE_NAME, verifySessionToken } from "@/lib/auth/session-token";
import { getPortalRequiredRole } from "@/lib/portal-config";
import type { UserRole } from "@/shared/types/auth";

const PROTECTED_ROLE_PREFIXES: Array<{ prefix: string; role: Extract<UserRole, "student" | "teacher" | "admin"> }> = [
  { prefix: "/student", role: "student" },
  { prefix: "/teacher", role: "teacher" },
  { prefix: "/admin", role: "admin" },
];

const AUTH_PATH_PREFIXES = ["/login"];
const LEGACY_LOCALE_PREFIXES = ["/zh", "/en"];

function routeUrl(request: NextRequest, path: string) {
  const target = request.nextUrl.clone();
  target.pathname = path;
  target.search = "";
  return target;
}

function isAuthPath(pathWithoutLocale: string) {
  return (
    pathWithoutLocale === "/" ||
    AUTH_PATH_PREFIXES.some((prefix) => pathWithoutLocale === prefix || pathWithoutLocale.startsWith(`${prefix}/`))
  );
}

export default async function proxy(request: NextRequest) {
  const pathname = request.nextUrl.pathname.replace(/\/$/, "") || "/";
  const legacyPrefix = LEGACY_LOCALE_PREFIXES.find((prefix) => pathname === prefix || pathname.startsWith(`${prefix}/`));

  if (legacyPrefix) {
    const target = request.nextUrl.clone();
    target.pathname = pathname.slice(legacyPrefix.length) || "/";
    return NextResponse.redirect(target);
  }

  const requiredPortalRole = getPortalRequiredRole();
  if (requiredPortalRole === "admin" && pathname === "/login/register") {
    return NextResponse.redirect(routeUrl(request, "/"));
  }

  const protectedRoute = PROTECTED_ROLE_PREFIXES.find(({ prefix }) => (
    pathname === prefix || pathname.startsWith(`${prefix}/`)
  ));

  const sessionToken = request.cookies.get(SESSION_COOKIE_NAME)?.value;
  const session = await verifySessionToken(sessionToken);

  if (protectedRoute) {
    if (requiredPortalRole && protectedRoute.role !== requiredPortalRole) {
      return NextResponse.redirect(routeUrl(request, "/forbidden"));
    }

    if (!session) {
      const target = routeUrl(request, "/");
      target.searchParams.set("next", request.nextUrl.pathname + request.nextUrl.search);
      return NextResponse.redirect(target);
    }

    if (!session.role) {
      return NextResponse.redirect(routeUrl(request, "/login/roles"));
    }

    if (session.role !== protectedRoute.role) {
      return NextResponse.redirect(routeUrl(request, "/forbidden"));
    }

    if (!session.roles.includes(protectedRoute.role)) {
      return NextResponse.redirect(routeUrl(request, "/forbidden"));
    }
  }

  if (isAuthPath(pathname) && session?.role) {
    if (!requiredPortalRole || session.role === requiredPortalRole) {
      return NextResponse.redirect(routeUrl(request, `/${session.role}/dashboard`));
    }
  }

  return NextResponse.next();
}

export const config = {
  matcher: "/((?!api|trpc|tools|_next|_vercel|.*\\..*).*)",
};
