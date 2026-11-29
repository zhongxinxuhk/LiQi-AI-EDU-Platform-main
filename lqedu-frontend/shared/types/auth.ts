// 用户角色类型
export type UserRole = "student" | "teacher" | "admin" | "researcher" | "mentor" | "auditor";

// 用户信息类型
export interface User {
  id: string;
  name: string;
  email: string;
  role: UserRole;
  avatar?: string;
  studentId?: string;
  department?: string;
}

// 会话载荷类型
export interface SessionPayload {
  userId: string;
  role: UserRole | null;
  roles: UserRole[];
  expiresAt: Date;
}

// 认证状态类型
export interface AuthState {
  isAuthenticated: boolean;
  user: User | null;
  isLoading: boolean;
}

// 登录请求类型
export interface LoginRequest {
  username: string;
  password: string;
  loginType: "student" | "teacher" | "admin";
}

// 登录响应类型
export interface LoginResponse {
  success: boolean;
  token?: string;
  user?: User;
  message?: string;
}
