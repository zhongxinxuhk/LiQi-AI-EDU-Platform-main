import "server-only";
import { getSession } from "@/lib/session";

export async function requireAdminSession() {
  const session = await getSession();
  if (!session || session.role !== "admin" || !session.roles.includes("admin")) {
    throw new Error("需要管理员权限。");
  }
  return session;
}

export function adminActorHeaders(userId: string) {
  return {
    "X-LQEDU-Actor-User-Id": userId,
  };
}
