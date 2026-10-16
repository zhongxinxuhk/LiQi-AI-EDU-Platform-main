import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");
export type ExamPaper = { id: string; courseId: string; title: string; description: string | null; status: string; startAt: string; endAt: string; durationMinutes: number; totalScore: number };
export type ExamQuestion = { id: string; type: string; stem: string; options: string[]; score: number; referenceAnswer?: string[] };
export type ExamResult = { id: string; status: string; score: number | null; submittedAt: string; answers: { questionId: string; answer: string[]; score: number | null }[] };
export type StudentExam = { exam: ExamPaper; questions: ExamQuestion[]; serverNow: string; attempt: { startedAt: string; deadlineAt: string } | null; result: ExamResult | null };
export type TeacherExam = { exam: ExamPaper; questions: ExamQuestion[]; submissions: { studentId: string; studentName: string; status: string; score: number | null; submittedAt: string }[] };
export const QUESTION_TYPES = ["SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE", "FILL_BLANK", "PROGRAMMING", "SUBJECTIVE"] as const;
const record = (v: unknown): v is Record<string, unknown> => !!v && typeof v === "object" && !Array.isArray(v);
const strings = (v: unknown): v is string[] => Array.isArray(v) && v.every(x => typeof x === "string");
const score = (v: unknown) => v === null || typeof v === "number" && Number.isFinite(v);
export function isExamPaper(v: unknown): v is ExamPaper {
  return record(v) && ["id", "courseId", "title", "status", "startAt", "endAt"].every(k => typeof v[k] === "string")
    && typeof v.durationMinutes === "number" && typeof v.totalScore === "number";
}
function validView(v: unknown): v is Record<string, unknown> & { exam: ExamPaper; questions: ExamQuestion[] } {
  return record(v) && isExamPaper(v.exam) && Array.isArray(v.questions) && v.questions.every(q => record(q)
    && typeof q.id === "string" && typeof q.type === "string" && typeof q.stem === "string" && strings(q.options) && typeof q.score === "number");
}
export function readStudentExam(v: unknown): StudentExam {
  if (!validView(v) || typeof v.serverNow !== "string" || !Number.isFinite(Date.parse(v.serverNow))) throw new Error(t("invalid"));
  if (v.attempt !== null && (!record(v.attempt) || typeof v.attempt.startedAt !== "string" || typeof v.attempt.deadlineAt !== "string"
    || !Number.isFinite(Date.parse(v.attempt.deadlineAt)))) throw new Error(t("invalid"));
  if (v.result !== null && (!record(v.result) || typeof v.result.id !== "string" || typeof v.result.status !== "string" || !score(v.result.score)
    || typeof v.result.submittedAt !== "string" || !Array.isArray(v.result.answers) || !v.result.answers.every(a => record(a)
      && typeof a.questionId === "string" && strings(a.answer) && score(a.score)))) throw new Error(t("invalid"));
  return v as unknown as StudentExam;
}
export function readTeacherExam(v: unknown): TeacherExam {
  if (!validView(v) || !v.questions.every(q => strings(q.referenceAnswer)) || !Array.isArray(v.submissions)
    || !v.submissions.every(s => record(s) && typeof s.studentId === "string" && typeof s.studentName === "string"
      && typeof s.status === "string" && score(s.score) && typeof s.submittedAt === "string")) throw new Error(t("invalid"));
  return v as unknown as TeacherExam;
}
export type ExamReview = { exam: ExamPaper; studentId: string; questions: ExamQuestion[]; result: ExamResult };
export function readExamReview(value: unknown): ExamReview {
  if (!validView(value) || typeof value.studentId !== "string" || !value.questions.every(q => strings(q.referenceAnswer)) || !value.result) throw new Error(t("invalid"));
  readStudentExam({ ...value, serverNow: new Date().toISOString(), attempt: null });
  return value as unknown as ExamReview;
}
export async function examRequest(url: string, init?: RequestInit): Promise<unknown> {
  const response = await fetch(url, { ...init, cache: "no-store", headers: { "Content-Type": "application/json", ...init?.headers } });
  const body: unknown = await response.json().catch(() => null);
  if (!response.ok) throw new Error(record(body) && typeof body.message === "string" ? body.message : t("saveFailed"));
  return body;
}
