import { NextRequest, NextResponse } from "next/server";
import createMiddleware from "next-intl/middleware";
import { routing } from "./i18n/routing";
import { decrypt } from "@/lib/session";
import type { UserRole } from "@/shared/types/auth";

// 创建 next-intl 中间件
const intlMiddleware = createMiddleware(routing);

// 路由权限映射
const routePermissions: Record<string, UserRole[]> = {
  "/student": ["student", "admin", "auditor"],
  "/teacher": ["teacher", "admin", "auditor"],
  "/admin": ["admin", "auditor"],
  "/research": ["teacher", "admin", "researcher", "auditor"],
};

// 公开路由（不需要认证）
const publicRoutes = ["/", "/login", "/login/teacher", "/login/admin"];

/**
 * 检查路由是否为公开路由
 */
function isPublicRoute(pathname: string): boolean {
  // 移除语言前缀（/zh 或 /en）
  const pathWithoutLocale = pathname.replace(/^\/(zh|en)/, "") || "/";
  return publicRoutes.some((route) => pathWithoutLocale === route || pathWithoutLocale.startsWith(route + "/"));
}

/**
 * 检查路由是否为受保护路由
 */
function isProtectedRoute(pathname: string): boolean {
  const pathWithoutLocale = pathname.replace(/^\/(zh|en)/, "") || "/";
  return Object.keys(routePermissions).some((route) => pathWithoutLocale.startsWith(route));
}

/**
 * 获取路由所需的角色
 */
function getRequiredRoles(pathname: string): UserRole[] {
  const pathWithoutLocale = pathname.replace(/^\/(zh|en)/, "") || "/";
  for (const [route, roles] of Object.entries(routePermissions)) {
    if (pathWithoutLocale.startsWith(route)) {
      return roles;
    }
  }
  return [];
}

export default async function proxy(req: NextRequest) {
  const { pathname } = req.nextUrl;

  // 1. 处理静态资源和 API 路由
  if (
    pathname.startsWith("/api") ||
    pathname.startsWith("/_next") ||
    pathname.includes(".")
  ) {
    return intlMiddleware(req);
  }

  // 2. 获取 session cookie
  const sessionCookie = req.cookies.get("session")?.value;

  // 3. 解密 session
  const session = sessionCookie ? await decrypt(sessionCookie) : null;
  const isAuthenticated = !!session?.userId;
  const userRole = session?.role;

  // 4. 处理公开路由
  if (isPublicRoute(pathname)) {
    // 如果已登录用户访问登录页，重定向到对应的 dashboard
    if (isAuthenticated && pathname.includes("/login")) {
      const locale = pathname.match(/^\/(zh|en)/)?.[1] || "zh";
      const dashboardUrl = new URL(`/${locale}/${userRole}/dashboard`, req.url);
      return NextResponse.redirect(dashboardUrl);
    }
    return intlMiddleware(req);
  }

  // 5. 处理受保护路由
  if (isProtectedRoute(pathname)) {
    // 5.1 未登录用户，重定向到登录页
    if (!isAuthenticated) {
      const locale = pathname.match(/^\/(zh|en)/)?.[1] || "zh";
      const loginUrl = new URL(`/${locale}/login`, req.url);
      // 保存原始 URL 用于登录后重定向
      loginUrl.searchParams.set("callbackUrl", pathname);
      return NextResponse.redirect(loginUrl);
    }

    // 5.2 检查角色权限
    const requiredRoles = getRequiredRoles(pathname);
    if (requiredRoles.length > 0 && userRole && !requiredRoles.includes(userRole)) {
      // 无权限，重定向到 403 页面
      const locale = pathname.match(/^\/(zh|en)/)?.[1] || "zh";
      const forbiddenUrl = new URL(`/${locale}/forbidden`, req.url);
      return NextResponse.redirect(forbiddenUrl);
    }
  }

  // 6. 其他路由使用 next-intl 中间件
  return intlMiddleware(req);
}

export const config = {
  matcher: "/((?!api|trpc|_next|_vercel|.*\\..*).*)",
};
