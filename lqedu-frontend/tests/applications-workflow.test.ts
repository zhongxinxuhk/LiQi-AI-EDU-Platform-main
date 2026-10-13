import { beforeEach, describe, expect, it, vi } from "vitest";

const { getSession, backendAdminJson } = vi.hoisted(() => ({ getSession: vi.fn(), backendAdminJson: vi.fn() }));
vi.mock("@/lib/session", () => ({ getSession }));
vi.mock("@/lib/backend-api", async importOriginal => ({
  ...await importOriginal<typeof import("@/lib/backend-api")>(), backendAdminJson,
}));

import { POST as create } from "@/app/api/student/applications/route";
import { GET as detail } from "@/app/api/student/applications/[id]/route";
import { GET as list } from "@/app/api/admin/applications/route";
import { POST as review } from "@/app/api/admin/applications/[id]/review/route";
import { BackendResponseError } from "@/lib/backend-api";
import { readApplicationDetail } from "@/lib/applications";

const ctx = { params: Promise.resolve({ id: "application-id" }) };
function request(body: unknown) {
  return new Request("http://localhost/api/student/applications", { method: "POST", body: JSON.stringify(body) });
}

describe("申请流程 BFF 身份与错误契约", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    getSession.mockResolvedValue({ userId: "student-id", role: "student", roles: ["student"] });
    backendAdminJson.mockResolvedValue({ id: "application-id" });
  });

  it("创建仅使用会话身份，不转发伪造申请状态", async () => {
    const response = await create(request({ title: "申请", category: "RESOURCE", detail: "说明", studentId: "victim", status: "APPROVED" }));
    expect(response.status).toBe(201);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/students/student-id/applications", {
      method: "POST", body: JSON.stringify({ title: "申请", category: "RESOURCE", detail: "说明" }),
    });
  });

  it("匿名创建在访问后端前返回 401", async () => {
    getSession.mockResolvedValue(null);
    expect((await create(request({}))).status).toBe(401);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });

  it("学生不能查询审批台或提交审批", async () => {
    expect((await list(new Request("http://localhost/api/admin/applications"))).status).toBe(403);
    expect((await review(request({ decision: "APPROVED", comment: "伪造" }), ctx)).status).toBe(403);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });

  it("详情固定本人路径并透传不可见申请的 404", async () => {
    backendAdminJson.mockRejectedValue(new BackendResponseError(404, "申请不存在。"));
    expect((await detail(new Request("http://localhost"), ctx)).status).toBe(404);
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/students/student-id/applications/application-id");
  });

  it("管理员审批剥离自报 reviewerId，并保留重复审批 409", async () => {
    getSession.mockResolvedValue({ userId: "admin-id", role: "admin", roles: ["admin"] });
    backendAdminJson.mockRejectedValue(new BackendResponseError(409, "申请已审批。"));
    const response = await review(request({ decision: "REJECTED", comment: "资料不足", reviewerId: "victim" }), ctx);
    expect(response.status).toBe(409);
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/applications/application-id/review", {
      method: "POST", body: JSON.stringify({ decision: "REJECTED", comment: "资料不足" }),
    });
  });

  it("管理列表只透传允许的筛选分页字段", async () => {
    getSession.mockResolvedValue({ userId: "admin-id", role: "admin", roles: ["admin"] });
    await list(new Request("http://localhost/api/admin/applications?status=PENDING&page=2&pageSize=20&studentId=victim"));
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/applications?status=PENDING&page=2&pageSize=20");
  });

  it.each([null, [], "invalid"])("非法创建体 %j 返回 400", async body => {
    expect((await create(request(body))).status).toBe(400);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });

  it("非法 JSON 返回 400，不调用后端", async () => {
    expect((await create(new Request("http://localhost", { method: "POST", body: "{" }))).status).toBe(400);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });

  it("异常详情不能被当作正常申请展示", () => {
    expect(() => readApplicationDetail({ id: "x", status: "APPROVED" })).toThrow();
    expect(() => readApplicationDetail(null)).toThrow();
  });
});
