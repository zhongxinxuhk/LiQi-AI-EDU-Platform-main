"use client";
import { useEffect, useRef, useState } from "react";
import { Alert, Button, Card, Form, InputNumber, Space, Spin, Typography } from "antd";
import { examRequest, readExamReview, type ExamReview } from "@/lib/exams";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");
export function ExamReviewPanel({ examId, studentId, onReviewed }: { examId: string; studentId: string; onReviewed: () => void }) {
  const [view, setView] = useState<ExamReview | null>(null), [error, setError] = useState(""), [busy, setBusy] = useState(false), [retry, setRetry] = useState(0);
  const sending = useRef(false);
  const url = `/api/teacher/exams/${encodeURIComponent(examId)}/submissions/${encodeURIComponent(studentId)}`;
  useEffect(() => {
    let cancelled = false;
    void examRequest(url).then(data => { if (!cancelled) { setView(readExamReview(data)); setError(""); } }).catch(e => { if (!cancelled) setError(e instanceof Error ? e.message : t("loadFailed")); });
    return () => { cancelled = true; };
  }, [url, retry]);
  async function submit(values: { scores: Record<string, number> }) {
    if (sending.current) return;
    sending.current = true; setBusy(true); setError("");
    try {
      setView(readExamReview(await examRequest(`${url}/review`, { method: "POST", body: JSON.stringify({ scores: Object.entries(values.scores).map(([questionId, score]) => ({ questionId, score })) }) })));
      onReviewed();
    } catch (e) {
      // 重复提交或响应丢失后回读真实状态；不把失败展示成成功。
      try { setView(readExamReview(await examRequest(url))); onReviewed(); } catch { /* 保留原始错误 */ }
      setError(e instanceof Error ? e.message : t("saveFailed"));
    } finally { sending.current = false; setBusy(false); }
  }
  return <Space orientation="vertical" style={{ width: "100%" }} size="middle">
    {error && <Alert type="error" title={error} action={<Button disabled={busy} onClick={() => setRetry(v => v + 1)}>{t("retry")}</Button>} />}
    {!view ? !error && <Spin /> : <>
      <Alert type={view.result.status === "PENDING_REVIEW" ? "info" : "success"} showIcon title={view.result.status === "PENDING_REVIEW" ? t("reviewRules") : t("reviewPublished")} />
      <Typography.Text>{t("score")}: {view.result.score ?? t("pending")} / {view.exam.totalScore}</Typography.Text>
      <Typography.Text type="secondary">{t(view.result.submissionSource === "TIMEOUT" ? "timeoutSubmitted" : "manualSubmitted")}</Typography.Text>
      <Form layout="vertical" disabled={busy || view.result.status !== "PENDING_REVIEW"} onFinish={submit}>
        {view.questions.map((q, index) => {
          const answer = view.result.answers.find(a => a.questionId === q.id);
          const manual = q.type === "SUBJECTIVE" || q.type === "PROGRAMMING";
          const format = (values: string[]) => values.map(value => q.type.endsWith("CHOICE") ? `${Number(value) + 1}. ${q.options[Number(value)] ?? ""}` : q.type === "TRUE_FALSE" ? t(value) : value).join("\n");
          return <Card key={q.id} size="small" className="mb-4" title={t("questionNumber", { number: index + 1 })}>
            <Typography.Paragraph style={{ whiteSpace: "pre-wrap" }}>{q.stem}</Typography.Paragraph>
            <Typography.Paragraph style={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>{t("studentAnswer")}: {format(answer?.answer ?? []) || t("unanswered")}</Typography.Paragraph>
            <Typography.Paragraph type="secondary" style={{ whiteSpace: "pre-wrap" }}>{t("reference")}: {format(q.referenceAnswer ?? []) || "—"}</Typography.Paragraph>
            {manual && view.result.status === "PENDING_REVIEW" ? <Form.Item name={["scores", q.id]} label={t("reviewScore", { max: q.score })} rules={[{ required: true, message: t("required") }, { type: "number", min: 0, max: q.score }]}>
              <InputNumber min={0} max={q.score} precision={2} style={{ width: "100%" }} />
            </Form.Item> : <Typography.Text>{t("score")}: {answer?.score ?? t("pending")} / {q.score}</Typography.Text>}
          </Card>;
        })}
        {view.result.status === "PENDING_REVIEW" && <Button type="primary" htmlType="submit" loading={busy}>{t("publishGrades")}</Button>}
      </Form>
    </>}
  </Space>;
}
