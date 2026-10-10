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

/**
 * 后端用户令牌对（P0-2 子束 1）。BFF 只透传、不验签 —— 令牌的效力最终由后端裁决：
 * - `accessToken`：dual / bearer 模式下作为 `Authorization: Bearer` 转发给后端；
 * - `refreshToken`：access 过期（401 + TOKEN_EXPIRED）时调 `/api/auth/token/refresh` 换新对；
 * - `deviceId`：登录时后端按同一值绑定（换设备即拒绝续期），登录路由从 SM2 信封内取。
 */
export interface AuthTokens {
  accessToken: string;
  refreshToken: string;
  deviceId?: string;
}

// 会话载荷类型
export interface SessionPayload {
  userId: string;
  role: UserRole | null;
  roles: UserRole[];
  expiresAt: Date;
  /**
   * 会话内嵌的令牌对。可选：旧会话与 legacy 模式（后端不返回 authTokens）下缺席，
   * 缺席即「无令牌」——backendAdminFetch 退回 Basic 旧路径。
   */
  auth?: AuthTokens | null;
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
