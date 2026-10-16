import { beforeEach, describe, expect, it, vi } from "vitest";
const { getSession, backendAdminJson } = vi.hoisted(() => ({ getSession: vi.fn(), backendAdminJson: vi.fn() }));
vi.mock("@/lib/session", () => ({ getSession }));
vi.mock("@/lib/backend-api", async original => ({ ...await original<typeof import("@/lib/backend-api")>(), backendAdminJson }));
import { POST as create, GET as list } from "@/app/api/teacher/exams/route";
import { POST as publish } from "@/app/api/teacher/exams/[id]/publish/route";
import { GET as detail } from "@/app/api/student/exams/[id]/route";
import { POST as start } from "@/app/api/student/exams/[id]/start/route";
import { POST as submit } from "@/app/api/student/exams/[id]/submissions/route";
import { POST as review } from "@/app/api/teacher/exams/[id]/submissions/[studentId]/review/route";
import { GET as reviewDetail } from "@/app/api/teacher/exams/[id]/submissions/[studentId]/route";
import { BackendResponseError } from "@/lib/backend-api";
import { readStudentExam, readTeacherExam } from "@/lib/exams";
const ctx = { params: Promise.resolve({ id: "exam-id" }) };
const request = (body: unknown) => new Request("http://localhost", { method: "POST", body: JSON.stringify(body) });
const session = (role: string) => getSession.mockResolvedValue({ userId: `${role}-id`, role, roles: [role] });
describe("考试 BFF 身份和数据契约", () => {
  const reviewContext = {params:Promise.resolve({id:"exam-id",studentId:"student-id"})};
  beforeEach(() => { vi.clearAllMocks(); session("student"); backendAdminJson.mockResolvedValue({}); });
  it("学生无法查看教师答卷或发布成绩", async()=>{
    expect((await reviewDetail(new Request("http://localhost"),reviewContext)).status).toBe(403);
    expect((await review(request({scores:[]}),reviewContext)).status).toBe(403);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });
  it("人工评阅只转发逐题分数并保留冲突", async()=>{
    session("teacher");backendAdminJson.mockRejectedValue(new BackendResponseError(409,"已评阅"));
    expect((await review(request({teacherId:"forged",totalScore:100,scores:[{questionId:"q",score:3,gradedBy:"forged"}]}),reviewContext)).status).toBe(409);
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/teacher-exams/exam-id/submissions/student-id/review",{method:"POST",body:JSON.stringify({scores:[{questionId:"q",score:3}]})});
  });
  it("非法评阅体不会访问后端", async()=>{
    session("teacher");expect((await review(request({scores:[null]}),reviewContext)).status).toBe(400);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });
  it("学生不能创建、发布或列出教师试卷", async () => {
    expect((await create(request({}))).status).toBe(403);
    expect((await publish(request({}), ctx)).status).toBe(403);
    expect((await list(new Request("http://localhost"))).status).toBe(403);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });
  it("匿名不能开始考试", async () => {
    getSession.mockResolvedValue(null);
    expect((await start(request({}), ctx)).status).toBe(401);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });
  it("详情和开考只使用会话学生身份", async () => {
    await detail(new Request("http://localhost?studentId=victim"), ctx);
    expect(backendAdminJson).toHaveBeenLastCalledWith("/api/admin/students/student-id/exams/exam-id");
    await start(request({ studentId: "victim", deadlineAt: "2099-01-01" }), ctx);
    expect(backendAdminJson).toHaveBeenLastCalledWith("/api/admin/students/student-id/exams/exam-id/start", { method: "POST" });
  });
  it("交卷剥离伪造成绩、身份和参考答案", async () => {
    const response = await submit(request({ studentId: "victim", score: 100, answers: [{ questionId: "q", answer: ["0"], score: 100, referenceAnswer: ["0"] }] }), ctx);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/students/student-id/exams/exam-id/submissions", {
      method: "POST", body: JSON.stringify({ answers: [{ questionId: "q", answer: ["0"] }] }),
    });
  });
  it.each([404, 409, 503])("后端 %i 按统一 BFF 规则映射", async status => {
    backendAdminJson.mockRejectedValue(new BackendResponseError(status, "考试操作失败"));
    expect((await submit(request({ answers: [] }), ctx)).status).toBe(status >= 500 ? 502 : status);
  });
  it("教师创建剥离发布状态与创建者", async () => {
    session("teacher");
    const fields = { courseId: "course", title: "考试", startAt: "start", endAt: "end", durationMinutes: 60,
      questions: [{ type: "TRUE_FALSE", stem: "题目", options: [], referenceAnswer: ["true"], score: 10 }] };
    expect((await create(request({ ...fields, createdBy: "victim", status: "PUBLISHED", totalScore: 100 }))).status).toBe(201);
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/teacher-exams", { method: "POST", body: JSON.stringify(fields) });
  });
  it("教师列表仅转发分页", async () => {
    session("teacher"); await list(new Request("http://localhost?page=2&pageSize=20&teacherId=victim"));
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/teacher-exams?page=2&pageSize=20");
  });
  it.each([null, [], "invalid"])("拒绝非法提交体 %j", async body => {
    expect((await submit(request(body), ctx)).status).toBe(400);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });
  it("非法计时或成绩响应不能显示为有效试卷", () => {
    expect(() => readStudentExam({ serverNow: "bad" })).toThrow();
    expect(() => readTeacherExam({ questions: [] })).toThrow();
  });
});
