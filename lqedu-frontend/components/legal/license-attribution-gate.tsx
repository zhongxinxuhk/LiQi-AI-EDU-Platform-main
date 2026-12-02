"use client";

import { usePathname } from "next/navigation";
import { LicenseAttribution } from "./license-attribution";

/**
 * 为不使用应用外壳的页面（首页、登录注册、403 等）提供常驻署名条。
 * 学生 / 教师 / 管理端外壳与登录页自行渲染署名，避免重复。
 */
export function LicenseAttributionGate() {
  const pathname = usePathname() || "/";
  const clean = pathname.replace(/^\/(zh|en)(?=\/|$)/, "");

  const hasOwnAttribution =
    /^\/(student|teacher|admin)(\/|$)/.test(clean) || clean === "/login";

  if (hasOwnAttribution) {
    return null;
  }

  return <LicenseAttribution variant="fixed" />;
}