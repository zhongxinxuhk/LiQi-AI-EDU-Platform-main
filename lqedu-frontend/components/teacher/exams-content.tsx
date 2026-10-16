"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Alert, Button, Card, Drawer, Empty, Form, Input, InputNumber, Select, Space, Table, Tag, Typography } from "antd";
import { getTranslations } from "@/lib/static-translations";
import { ExamReviewPanel } from "./exam-review";
import { examRequest, isExamPaper, readTeacherExam, QUESTION_TYPES, type ExamPaper, type TeacherExam } from "@/lib/exams";

const t = getTranslations("ExamWorkflow");
type DraftQuestion = { type: string; stem: string; options?: string; reference?: string; score: number };
type Draft = { courseId: string; title: string; description?: string; startAt: string; endAt: string; durationMinutes: number; questions: DraftQuestion[] };
const blank = (): DraftQuestion => ({ type: "SINGLE_CHOICE", stem: "", options: "", reference: "", score: 10 });
const required = [{ required: true, message: t("required") }];

function QuestionFields({ index }: { index: number }) {
  const form = Form.useFormInstance<Draft>();
  const type = Form.useWatch(["questions", index, "type"], form) ?? "SINGLE_CHOICE";
  const choice = type.endsWith("CHOICE");
  return <>
    <div className="grid gap-x-4 sm:grid-cols-2">
      <Form.Item label={t("type")} name={[index, "type"]} rules={required}>
        <Select options={QUESTION_TYPES.map(value => ({ value, label: t(`types.${value}`) }))}
          onChange={() => { form.setFieldValue(["questions", index, "reference"], ""); form.setFieldValue(["questions", index, "options"], ""); }} />
      </Form.Item>
      <Form.Item label={t("score")} name={[index, "score"]} rules={required}><InputNumber min={0.01} max={9999.99} precision={2} style={{ width: "100%" }} /></Form.Item>
    </div>
    <Form.Item label={t("stem")} name={[index, "stem"]} rules={[...required, { whitespace: true, max: 10000 }]}><Input.TextArea rows={3} maxLength={10000} /></Form.Item>
    {choice && <Form.Item label={t("optionsHint")} name={[index, "options"]} rules={[...required, {
      validator: (_, value: string = "") => {
        const options = value.split("\n").map(v => v.trim());
        return options.length >= 2 && options.length <= 20 && options.every(Boolean) && new Set(options).size === options.length
          ? Promise.resolve() : Promise.reject(new Error(t("invalidOptions")));
      },
    }]}><Input.TextArea rows={4} /></Form.Item>}
    <Form.Item label={choice ? t("choiceReferenceHint") : type === "TRUE_FALSE" ? t("reference") : t("referenceHint")}
      name={[index, "reference"]} rules={type === "PROGRAMMING" || type === "SUBJECTIVE" ? [] : [...required, {
        validator: (_, value: string = "") => {
          if (!choice) return Promise.resolve();
          const indices = value.split(",").map(v => v.trim());
          const count = (form.getFieldValue(["questions", index, "options"]) ?? "").split("\n").length;
          return indices.every(v => /^[1-9]\d*$/.test(v) && Number(v) <= count) && new Set(indices).size === indices.length
            && (type !== "SINGLE_CHOICE" || indices.length === 1) ? Promise.resolve() : Promise.reject(new Error(t("invalidReference")));
        },
      }]}>
      {type === "TRUE_FALSE" ? <Select options={["true", "false"].map(value => ({ value, label: t(value) }))} /> : <Input.TextArea rows={2} />}
    </Form.Item>
  </>;
}

export function TeacherExams() {
  const [items, setItems] = useState<ExamPaper[]>([]);
  const [courses, setCourses] = useState<{ id: string; name: string }[]>([]);
  const [page, setPage] = useState(1);
  const [detail, setDetail] = useState<TeacherExam | null>(null);
  const [reviewStudent, setReviewStudent] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [form] = Form.useForm<Draft>();
  const active = useRef(false);
  const generation = useRef(0);
  const load = useCallback(async () => {
    const version = ++generation.current;
    setLoading(true); setError("");
    try {
      const [papers, courseData] = await Promise.all([examRequest(`/api/teacher/exams?page=${page}&pageSize=20`), examRequest("/api/teacher/courses")]);
      if (!Array.isArray(papers) || !papers.every(isExamPaper) || !Array.isArray(courseData)
        || !courseData.every(c => c && typeof c.id === "string" && typeof c.name === "string")) throw new Error(t("invalid"));
      if (version === generation.current) { setItems(papers); setCourses(courseData); }
    } catch (e) { if (version === generation.current) setError(e instanceof Error ? e.message : t("loadFailed")); }
    finally { if (version === generation.current) setLoading(false); }
  }, [page]);
  useEffect(() => { const timer = setTimeout(() => void load(), 0); return () => clearTimeout(timer); }, [load]);
  async function create(values: Draft) {
    if (active.current) return;
    active.current = true; setBusy(true); setError(""); setNotice("");
    try {
      const request = { ...values, startAt: new Date(values.startAt).toISOString(), endAt: new Date(values.endAt).toISOString(),
        questions: values.questions.map(q => ({ type: q.type, stem: q.stem, score: q.score,
          options: q.type.endsWith("CHOICE") ? (q.options ?? "").split("\n").map(s => s.trim()) : [],
          referenceAnswer: q.type.endsWith("CHOICE") ? (q.reference ?? "").split(",").map(s => String(Number(s.trim()) - 1))
            : q.reference ? q.type === "PROGRAMMING" || q.type === "SUBJECTIVE" ? [q.reference.trim()] : q.reference.split("\n").map(s => s.trim()) : [],
        })) };
      const view = readTeacherExam(await examRequest("/api/teacher/exams", { method: "POST", body: JSON.stringify(request) }));
      setDetail(view); setCreating(false); form.resetFields(); setNotice(t("created")); await load();
    } catch (e) { setError(e instanceof Error ? e.message : t("saveFailed")); }
    finally { active.current = false; setBusy(false); }
  }
  async function open(id: string, publish = false) {
    if (active.current) return;
    active.current = true; setBusy(true); setError(""); setNotice("");
    try {
      setDetail(readTeacherExam(await examRequest(`/api/teacher/exams/${encodeURIComponent(id)}${publish ? "/publish" : ""}`, publish ? { method: "POST" } : undefined)));
      if (publish) { setNotice(t("published")); await load(); }
    } catch (e) { setError(e instanceof Error ? e.message : t("saveFailed")); }
    finally { active.current = false; setBusy(false); }
  }
  return <div className="platform-page">
    <div className="flex flex-wrap items-center justify-between gap-3"><Typography.Title level={3}>{t("teacherTitle")}</Typography.Title>
      <Button type="primary" disabled={busy || loading} onClick={() => { setCreating(true); setDetail(null); }}>{t("create")}</Button></div>
    <Alert type="info" showIcon title={t("teacherRules")} />
    {error && <Alert type="error" showIcon title={error} action={<Button disabled={busy} onClick={() => void load()}>{t("retry")}</Button>} />}
    {notice && <Alert type="success" showIcon title={notice} />}
    <Card><Table<ExamPaper> rowKey="id" dataSource={items} loading={loading} pagination={false} scroll={{ x: 700 }}
      locale={{ emptyText: <Empty description={t("empty")} /> }} columns={[
        { title: t("title"), dataIndex: "title" },
        { title: t("status"), dataIndex: "status", render: (status: string) => <Tag color={status === "PUBLISHED" ? "processing" : "default"}>{t(`statuses.${status}`)}</Tag> },
        { title: t("startAt"), dataIndex: "startAt", render: (value: string) => new Date(value).toLocaleString() },
        { title: t("score"), dataIndex: "totalScore" },
        { title: t("view"), key: "action", render: (_, paper) => <Button disabled={busy} onClick={() => void open(paper.id)}>{t("view")}</Button> },
      ]} />
      <Space className="mt-4"><Button disabled={page === 1 || busy || loading} onClick={() => setPage(p => p - 1)}>{t("previous")}</Button><span>{page}</span>
        <Button disabled={items.length < 20 || busy || loading} onClick={() => setPage(p => p + 1)}>{t("next")}</Button></Space>
    </Card>
    <Drawer title={t("create")} open={creating} size={760} closable={!busy} onClose={() => !busy && setCreating(false)}>
      {error && <Alert type="error" title={error} className="mb-4" />}
      <Form form={form} layout="vertical" disabled={busy} initialValues={{ durationMinutes: 60, questions: [blank()] }} onFinish={create} scrollToFirstError>
        <div className="grid gap-x-4 sm:grid-cols-2">
          <Form.Item label={t("course")} name="courseId" rules={required}><Select placeholder={t("selectCourse")} options={courses.map(c => ({ value: c.id, label: c.name }))} /></Form.Item>
          <Form.Item label={t("title")} name="title" rules={[...required, { whitespace: true, max: 200 }]}><Input maxLength={200} /></Form.Item>
          <Form.Item label={t("startAt")} name="startAt" rules={required}><Input type="datetime-local" /></Form.Item>
          <Form.Item label={t("endAt")} name="endAt" dependencies={["startAt"]} rules={[...required, {
            validator: (_, value) => !value || new Date(value) > new Date(form.getFieldValue("startAt")) ? Promise.resolve() : Promise.reject(new Error(t("invalidWindow"))),
          }]}><Input type="datetime-local" /></Form.Item>
          <Form.Item label={t("duration")} name="durationMinutes" rules={required}><InputNumber min={1} max={480} precision={0} style={{ width: "100%" }} /></Form.Item>
        </div>
        <Form.Item label={t("description")} name="description"><Input.TextArea rows={3} maxLength={5000} showCount /></Form.Item>
        <Form.List name="questions">{(fields, { add, remove }) => <>
          {fields.map(field => <Card key={field.key} title={t("questionNumber", { number: field.name + 1 })} className="mb-4"
            extra={<Button danger type="text" disabled={busy || fields.length === 1} onClick={() => remove(field.name)}>{t("removeQuestion")}</Button>}>
            <QuestionFields index={field.name} />
          </Card>)}
          <Space wrap><Button disabled={busy || fields.length >= 100} onClick={() => add(blank())}>{t("addQuestion")}</Button>
            <Button type="primary" htmlType="submit" loading={busy}>{t("saveDraft")}</Button></Space>
        </>}</Form.List>
      </Form>
    </Drawer>
    <Drawer title={detail?.exam.title} open={!!detail} size={760} closable={!busy} onClose={() => !busy && setDetail(null)}>
      {detail && <Space orientation="vertical" size="large" style={{ width: "100%" }}>
        {error && <Alert type="error" title={error} />}
        {notice && <Alert type="success" title={notice} />}
        <Typography.Text>{t("window")}: {new Date(detail.exam.startAt).toLocaleString()} — {new Date(detail.exam.endAt).toLocaleString()}</Typography.Text>
        {detail.exam.status === "DRAFT" && <Button type="primary" loading={busy} onClick={() => void open(detail.exam.id, true)}>{t("publish")}</Button>}
        {detail.questions.map((q, i) => <Card key={q.id} size="small" title={t("questionNumber", { number: i + 1 })}>
          <Typography.Paragraph style={{ whiteSpace: "pre-wrap" }}>{q.stem} ({q.score})</Typography.Paragraph>
          {q.options.map((option, n) => <p key={n}>{n + 1}. {option}</p>)}
          <Typography.Text type="secondary">{t("reference")}: {q.referenceAnswer?.map(a => q.type.endsWith("CHOICE") ? String(Number(a) + 1) : a).join(" / ") || t("pending")}</Typography.Text>
        </Card>)}
        <Typography.Title level={5}>{t("results")}</Typography.Title>
        <Table rowKey="studentId" dataSource={detail.submissions} scroll={{ x: 480 }} locale={{ emptyText: t("noSubmissions") }} columns={[
          { title: t("review"), key: "review", render: (_, item) => <Button onClick={() => setReviewStudent(item.studentId)}>{t("review")}</Button> },
          { title: t("student"), dataIndex: "studentName" }, { title: t("score"), dataIndex: "score", render: (score: number | null) => score ?? t("pending") },
          { title: t("submittedAt"), dataIndex: "submittedAt", render: (value: string) => new Date(value).toLocaleString() },
        ]} />
        <Drawer title={t("review")} open={!!reviewStudent} size={680} onClose={() => setReviewStudent(null)} destroyOnHidden>
          {reviewStudent && <ExamReviewPanel key={`${detail.exam.id}-${reviewStudent}`} examId={detail.exam.id} studentId={reviewStudent}
            onReviewed={() => { void examRequest(`/api/teacher/exams/${encodeURIComponent(detail.exam.id)}`).then(data => { const next = readTeacherExam(data); setDetail(current => current?.exam.id === next.exam.id ? next : current); }).catch(() => setError(t("loadFailed"))); }} />}
        </Drawer>
      </Space>}
    </Drawer>
  </div>;
}
