import type { AuthRole, AuthenticatedIdentity } from "@/lib/auth/identity";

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
  student: "学生",
  teacher: "教师",
  admin: "管理员",
};

export function providerLabel(provider?: string, displayLabel?: string) {
  if (displayLabel) return displayLabel;
  if (provider === "feishu") return "飞书";
  if (provider === "chaoxing") return "学习通";
  if (provider === "today-campus") return "今日校园";
  return provider ?? "账号资料";
}

export function getDisplayName(identity: AuthenticatedIdentity | null | undefined) {
  if (!identity) return "未登录用户";
  return identity.profile?.displayNameZh || identity.profile?.displayNameEn || identity.username || "未命名用户";
}

export function getInitial(identity: AuthenticatedIdentity | null | undefined) {
  const name = getDisplayName(identity).trim();
  return name ? Array.from(name)[0] : "用";
}

export function getIdentityOptions(identity: AuthenticatedIdentity | null | undefined): DisplayIdentityOption[] {
  if (!identity) return [];
  const profile = identity.profile;
  const base: DisplayIdentityOption = {
    id: "profile",
    source: "profile",
    providerLabel: "账号资料",
    title: "自定义展示资料",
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

export function formatIdentityLine(option: DisplayIdentityOption | null | undefined) {
  if (!option) return "未设置展示单位";
  const parts = [option.identityNumber, option.collegeName || option.majorName].filter(Boolean);
  return parts.length > 0 ? parts.join(" · ") : "未设置学工号/单位";
}

export function formatUnitBreadcrumb(option: DisplayIdentityOption | null | undefined) {
  return {
    school: option?.schoolName || "未设置学校",
    unit: option?.collegeName || option?.majorName || "未设置院系",
  };
}
