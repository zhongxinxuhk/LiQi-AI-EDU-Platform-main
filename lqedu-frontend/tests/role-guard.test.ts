import { describe, expect, it } from "vitest";
import { isRoleDenied } from "@/lib/auth/role-guard";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";

function identityWithRoles(roles: AuthenticatedIdentity["roles"]): AuthenticatedIdentity {
  return {
    userId: "00000000-0000-0000-0000-000000000000",
    username: "unit-test",
    roles,
    status: "ACTIVE",
  };
}

describe("isRoleDenied（布局级权威角色复核的纯判定，P1-13）", () => {
  it("身份含目标角色 → 不拒绝", () => {
    expect(isRoleDenied(identityWithRoles(["admin"]), "admin")).toBe(false);
    expect(isRoleDenied(identityWithRoles(["teacher"]), "teacher")).toBe(false);
    expect(isRoleDenied(identityWithRoles(["student"]), "student")).toBe(false);
  });

  it("身份不含目标角色 → 拒绝", () => {
    expect(isRoleDenied(identityWithRoles(["student"]), "admin")).toBe(true);
    expect(isRoleDenied(identityWithRoles(["admin"]), "teacher")).toBe(true);
  });

  it("角色列表为空 → 拒绝（后端记录里没有任何角色）", () => {
    expect(isRoleDenied(identityWithRoles([]), "admin")).toBe(true);
    expect(isRoleDenied(identityWithRoles([]), "student")).toBe(true);
  });

  it("identity 为 null（会话有效但身份取不到）→ 不拒绝，交展示层降级", () => {
    // null 是故障而不是权限结论：不能把「后端不可达」伪装成「无权限」。
    expect(isRoleDenied(null, "admin")).toBe(false);
    expect(isRoleDenied(null, "teacher")).toBe(false);
    expect(isRoleDenied(null, "student")).toBe(false);
  });

  it("多角色中含目标角色即可通过（教师兼管理员），其余角色仍被拒", () => {
    const identity = identityWithRoles(["teacher", "admin"]);
    expect(isRoleDenied(identity, "teacher")).toBe(false);
    expect(isRoleDenied(identity, "admin")).toBe(false);
    expect(isRoleDenied(identity, "student")).toBe(true);
  });
});