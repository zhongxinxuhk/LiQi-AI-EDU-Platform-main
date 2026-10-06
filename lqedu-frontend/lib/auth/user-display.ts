import type { AuthRole, AuthenticatedIdentity } from "@/lib/auth/identity";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Common.identity");

export type IdentitySource = "profile" | "external";

export interface DisplayIdentityOption {
  id: string;
  source: IdentitySource;
  provider?: string;
  providerLabel: string;
  title: string;
  identityNumber: string;
  schoolName: string;
  collegeName: string;
  majorName: string;
  status?: string;
}

export const ROLE_LABELS: Record<AuthRole, string> = {
  student: t("roleStudent"),
  teacher: t("roleTeacher"),
  admin: t("roleAdmin"),
};

export function providerLabel(provider?: string, displayLabel?: string) {
  if (displayLabel) return displayLabel;
  if (provider === "feishu") return t("providerFeishu");
  if (provider === "chaoxing") return t("providerChaoxing");
  if (provider === "today-campus") return t("providerTodayCampus");
  return provider ?? t("providerProfile");
}

/**
 * 身份取不到时统一使用的占位文案。
 *
 * ⚠️ **不要改回「未登录用户」**（2026-10-05 修正）。本模块所有这些「identity 为 null」的
 * 分支，在线上只有一个来源：`getCurrentIdentity()` 拿不到身份。而它的全部调用点都落在
 * `proxy.ts` 的保护前缀（`/student`、`/teacher`、`/admin`）之内 —— 没有合法且角色匹配的
 * 会话的请求在 proxy 层就被 302 到 `/login` 了，根本走不到渲染。
 * 也就是说：**能看到这段文案的用户，必然是已经登录的**。
 * 原先那句「未登录用户」既是对用户的假话，又把「取身份失败」这个真实故障
 * 伪装成了一个看似正常的登录态，排查时看不到任何线索。
 * 宁可显示「不可用」，也不要显示一个错误的结论。
 *
 * 文案同时被顶栏 / 侧栏 / 资料卡复用，长度控制在 8 个汉字以内，
 * 免得在侧栏资料卡（内宽约 164px）里折行。
 */
export const IDENTITY_UNAVAILABLE = t("unavailable");

export function getDisplayName(identity: AuthenticatedIdentity | null | undefined) {
  if (!identity) return IDENTITY_UNAVAILABLE;
  return identity.profile?.displayNameZh || identity.profile?.displayNameEn || identity.username || t("unnamedUser");
}

export function getInitial(identity: AuthenticatedIdentity | null | undefined) {
  // 取不到身份时不要拿占位文案的首字去当头图（会显示成一个毫无意义的「身」），用问号表意。
  if (!identity) return "?";
  const name = getDisplayName(identity).trim();
  return name ? Array.from(name)[0] : t("initialFallback");
}

export function getIdentityOptions(identity: AuthenticatedIdentity | null | undefined): DisplayIdentityOption[] {
  if (!identity) return [];
  const profile = identity.profile;
  const base: DisplayIdentityOption = {
    id: "profile",
    source: "profile",
    providerLabel: t("providerProfile"),
    title: t("customProfile"),
    identityNumber: profile?.identityNumber ?? "",
    schoolName: profile?.schoolName ?? "",
    collegeName: profile?.collegeName ?? profile?.departmentInfo ?? "",
    majorName: profile?.majorName ?? "",
    status: "BOUND",
  };
  const external = (identity.externalIdentities ?? [])
    .filter((item) => item.status !== "UNBOUND")
    .map((item): DisplayIdentityOption => ({
      id: item.id,
      source: "external",
      provider: item.provider,
      providerLabel: providerLabel(item.provider, item.displayLabel),
      title: providerLabel(item.provider, item.displayLabel),
      identityNumber: item.identityNumber ?? item.employeeNo ?? "",
      schoolName: item.schoolName ?? "",
      collegeName: item.collegeName ?? "",
      majorName: item.majorName ?? "",
      status: item.status,
    }));
  return [base, ...external];
}

export function getActiveIdentityOption(identity: AuthenticatedIdentity | null | undefined) {
  const options = getIdentityOptions(identity);
  const activeId = identity?.profile?.activeIdentityId ?? "profile";
  return options.find((option) => option.id === activeId) ?? options[0] ?? null;
}

/**
 * 账号菜单里的「学工号 · 单位」展示行。
 *
 * <p>`option === null` 与 `identity === null` 严格等价 —— `getActiveIdentityOption()`
 * 只要拿到 identity 就一定返回 `base` 这一项，所以这里的 null 分支同样只可能表示
 * 「身份取不到」。不能用「未设置…」这种「已登录但没填」的口径去描述它，
 * 那等于把故障说成正常状态。「未设置…」只留给「option 存在、但对应字段为空」的场合。
 */
export function formatIdentityLine(option: DisplayIdentityOption | null | undefined) {
  if (!option) return IDENTITY_UNAVAILABLE;
  const parts = [option.identityNumber, option.collegeName || option.majorName].filter(Boolean);
  return parts.length > 0 ? parts.join(" · ") : t("noIdentityNumberOrUnit");
}

/** 顶栏面包屑（学校 › 院系）。null 分支的语义同 {@link formatIdentityLine}。 */
export function formatUnitBreadcrumb(option: DisplayIdentityOption | null | undefined) {
  if (!option) return { school: IDENTITY_UNAVAILABLE, unit: IDENTITY_UNAVAILABLE };
  return {
    school: option.schoolName || t("noSchool"),
    unit: option.collegeName || option.majorName || t("noUnit"),
  };
}
