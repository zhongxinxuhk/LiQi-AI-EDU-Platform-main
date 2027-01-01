import type { UserRole } from "@/shared/types/auth";

export type PortalMode = "student" | "teacher" | "admin" | "all";

export function getPortalMode(): PortalMode {
  const raw = (
    process.env.LQEDU_PORTAL_ROLE ??
    process.env.NEXT_PUBLIC_PORTAL_ROLE ??
    "all"
  )
    .trim()
    .toLowerCase();
  if (raw === "student" || raw === "teacher" || raw === "admin") {
    return raw;
  }
  return "all";
}

export function getPortalSessionCookieName(): string {
  const custom = process.env.LQEDU_SESSION_COOKIE_NAME?.trim();
  if (custom) return custom;
  const mode = getPortalMode();
  switch (mode) {
    case "student":
      return "lqedu_student_session";
    case "teacher":
      return "lqedu_teacher_session";
    case "admin":
      return "lqedu_ops_session";
    default:
      return "session";
  }
}

export function getPortalRequiredRole(): Extract<UserRole, "student" | "teacher" | "admin"> | null {
  const mode = getPortalMode();
  return mode === "all" ? null : mode;
}

export function getPortalHomeDashboard(role?: UserRole | null): string {
  const required = getPortalRequiredRole();
  const targetRole = required ?? role ?? "student";
  if (targetRole === "admin") return "/admin/dashboard";
  if (targetRole === "teacher") return "/teacher/dashboard";
  return "/student/dashboard";
}

export interface PortalBranding {
  role: PortalMode;
  appTitle: string;
  loginTitle: string;
  loginSubtitle: string;
  brandHeadline: string;
  brandDesc: string;
  accountPlaceholder: string;
  allowRegister: boolean;
  defaultDashboard: string;
}

export function getPortalBranding(mode: PortalMode = getPortalMode()): PortalBranding {
  switch (mode) {
    case "student":
      return {
        role: "student",
        appTitle: "FORGE AI LAB · 学生学习与实训平台",
        loginTitle: "学生端登录",
        loginSubtitle: "学生身份认证",
        brandHeadline: "高校人工智能\n学生实训工作台",
        brandDesc: "课程学习、在线实验容器、自动评测提交、竞赛实训与通知工单，一站式学习入口",
        accountPlaceholder: "请输入学号 / 邮箱 / 账号",
        allowRegister: true,
        defaultDashboard: "/student/dashboard",
      };
    case "teacher":
      return {
        role: "teacher",
        appTitle: "FORGE AI LAB · 教师教学工作台",
        loginTitle: "教师端登录",
        loginSubtitle: "教师身份认证",
        brandHeadline: "高校人工智能\n教师教学工作台",
        brandDesc: "课程与班级管理、实训模板编排、在线批改评分、课堂实时监控与学情分析",
        accountPlaceholder: "请输入教师工号 / 邮箱 / 账号",
        allowRegister: true,
        defaultDashboard: "/teacher/dashboard",
      };
    case "admin":
      return {
        role: "admin",
        appTitle: "FORGE AI LAB · 业务运营中后台",
        loginTitle: "运营中后台登录",
        loginSubtitle: "运营与教务管理员认证",
        brandHeadline: "FORGE AI LAB\n业务运营中后台",
        brandDesc: "机构租户与配额运营、用户角色治理、课程实训内容审核、全端公告触达与工单中心",
        accountPlaceholder: "请输入管理员账号 / 工号",
        allowRegister: false,
        defaultDashboard: "/admin/dashboard",
      };
    default:
      return {
        role: "all",
        appTitle: "FORGE AI LAB · 人工智能教学与实验平台",
        loginTitle: "账号密码登录",
        loginSubtitle: "统一身份认证",
        brandHeadline: "高校人工智能\n教学与实验平台",
        brandDesc: "课程管理、在线实验、模型实训与算力调度，统一在同一套账号和权限体系中",
        accountPlaceholder: "请输入学号 / 工号 / 管理员账号",
        allowRegister: true,
        defaultDashboard: "/student/dashboard",
      };
  }
}
