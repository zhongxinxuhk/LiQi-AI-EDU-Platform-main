import { beforeEach, describe, expect, it, vi } from "vitest";
const { getSession, backendAdminJson } = vi.hoisted(() => ({ getSession: vi.fn(), backendAdminJson: vi.fn() }));
vi.mock("@/lib/session", () => ({ getSession }));
vi.mock("@/lib/backend-api", async original => ({ ...await original<typeof import("@/lib/backend-api")>(), backendAdminJson }));
import { POST as create, GET as list } from "@/app/api/teacher/exams/route";
import { POST as publish } from "@/app/api/teacher/exams/[id]/publish/route";
import { GET as detail } from "@/app/api/student/exams/[id]/route";
import { POST as start } from "@/app/api/student/exams/[id]/start/route";
import { POST as submit } from "@/app/api/student/exams/[id]/submissions/route";
import { PUT as saveDraft } from "@/app/api/student/exams/[id]/draft/route";
import { POST as review } from "@/app/api/teacher/exams/[id]/submissions/[studentId]/review/route";
import { GET as reviewDetail } from "@/app/api/teacher/exams/[id]/submissions/[studentId]/route";
import { GET as gradebook } from "@/app/api/teacher/courses/[id]/gradebook/route";
import { GET as profile } from "@/app/api/student/profile/route";
import { GET as notification } from "@/app/api/student/notifications/[id]/route";
import { BackendResponseError } from "@/lib/backend-api";
import { readStudentExam, readTeacherExam, readExamDraft, sameExamAnswers } from "@/lib/exams";
const ctx = { params: Promise.resolve({ id: "exam-id" }) };
const request = (body: unknown) => new Request("http://localhost", { method: "POST", body: JSON.stringify(body) });
const session = (role: string) => getSession.mockResolvedValue({ userId: `${role}-id`, role, roles: [role] });
describe("考试 BFF 身份和数据契约", () => {
  const reviewContext = {params:Promise.resolve({id:"exam-id",studentId:"student-id"})};
  beforeEach(() => { vi.clearAllMocks(); session("student"); backendAdminJson.mockResolvedValue({}); });
  it("成绩册按教师会话转发，学生不可访问", async () => {
    const req = new Request("http://localhost?teacherId=other");
    const course = { params: Promise.resolve({ id: "course-id" }) };
    expect((await gradebook(req, course)).status).toBe(403);
    session("teacher");
    const rows = [{ studentId: "learner", averageScore: 70, examGradedCount: 1, examAverageScore: 0 }];
    backendAdminJson.mockResolvedValue({ rows });
    expect(await (await gradebook(req, course)).json()).toEqual({ rows });
    expect(backendAdminJson).toHaveBeenCalledOnce();
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/teachers/teacher-id/courses/course-id/gradebook");
  });
  it("档案、成绩通知和查分均使用当前学生身份", async () => {
    const req = new Request("http://localhost?studentId=other");
    const examGrades = [{ courseId: "course-id", gradedCount: 1, averageScore: 0 }];
    const payload = { score: { examGradedCount: 1, examAverageScore: 0 }, grades: [], examGrades };
    backendAdminJson.mockResolvedValueOnce(payload);
    expect(await (await profile(req)).json()).toEqual(payload);
    await notification(req, { params: Promise.resolve({ id: "notice-id" }) });
    await detail(req, ctx);
    expect(backendAdminJson.mock.calls.map(([path]) => path)).toEqual([
      "/api/admin/students/student-id/profile/summary",
      "/api/admin/students/student-id/notifications/notice-id",
      "/api/admin/students/student-id/exams/exam-id",
    ]);
  });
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
    const response = await submit(request({ revision: 3, studentId: "victim", score: 100, answers: [{ questionId: "q", answer: ["0"], score: 100, referenceAnswer: ["0"] }] }), ctx);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/students/student-id/exams/exam-id/submissions", {
      method: "POST", body: JSON.stringify({ revision: 3, answers: [{ questionId: "q", answer: ["0"] }] }),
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
  it("草稿仅转发会话身份、版本与原始答案，剥离自报时间和分数", async () => {
    const response = await saveDraft(request({ studentId: "victim", revision: 2, savedAt: "forged", answers: [{ questionId: "q", answer: ["  code\n"], score: 99 }] }), ctx);
    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("no-store");
    expect(backendAdminJson).toHaveBeenCalledWith("/api/admin/students/student-id/exams/exam-id/draft",
      {method:"PUT",body:JSON.stringify({revision:2,answers:[{questionId:"q",answer:["  code\n"]}]})});
  });
  it.each(["teacher", "admin"])("%s 不可通过学生 BFF 保存草稿", async role => {
    session(role);expect((await saveDraft(request({revision:0,answers:[]}),ctx)).status).toBe(403);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });
  it("匿名不可保存草稿", async () => {
    getSession.mockResolvedValue(null);
    expect((await saveDraft(request({revision:0,answers:[]}),ctx)).status).toBe(401);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });
  it.each([{}, {revision:-1,answers:[]}, {revision:0.5,answers:[]}, {revision:0,answers:[null]}, {revision:0,answers:"bad"}])("非法草稿体被拒绝 %j", async body => {
    expect((await saveDraft(request(body),ctx)).status).toBe(400);
    expect(backendAdminJson).not.toHaveBeenCalled();
  });
  it("草稿版本冲突保留 409", async () => {
    backendAdminJson.mockRejectedValue(new BackendResponseError(409,"版本冲突"));
    expect((await saveDraft(request({revision:0,answers:[]}),ctx)).status).toBe(409);
  });
  it("草稿响应必须有有效版本、时间与非重复题号", () => {
    const valid={revision:1,savedAt:"2026-10-20T08:00:00Z",answers:[{questionId:"q",answer:["  code\n"]}]};
    expect(readExamDraft(valid)).toEqual(valid);
    for(const invalid of [{...valid,revision:-1},{...valid,savedAt:"bad"},{...valid,answers:[...valid.answers,...valid.answers]},undefined])
      expect(()=>readExamDraft(invalid)).toThrow();
  });
  it("响应丢失确认忽略题目排列但不忽略答案空白或答案次序", () => {
    const a=[{questionId:"b",answer:["  code\n"]},{questionId:"a",answer:["1","2"]}];
    expect(sameExamAnswers(a,[a[1],a[0]])).toBe(true);
    expect(sameExamAnswers(a,[{questionId:"b",answer:["code"]},a[1]])).toBe(false);
    expect(sameExamAnswers(a,[a[0],{questionId:"a",answer:["2","1"]}])).toBe(false);
  });
});
