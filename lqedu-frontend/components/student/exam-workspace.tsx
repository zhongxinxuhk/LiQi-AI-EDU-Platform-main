"use client";
import { TextareaField } from "@/components/ui/form-controls";
import { Radio, Checkbox, Space } from "antd";
import { useCallback, useEffect, useRef, useState } from "react";
import { Link } from "@/lib/navigation";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { getTranslations } from "@/lib/static-translations";
import { examRequest, readStudentExam, type StudentExam } from "@/lib/exams";
const t = getTranslations("ExamWorkflow");

export function ExamWorkspace({ id }: { id: string }) {
  const [view, setView] = useState<StudentExam | null>(null);
  const [answers, setAnswers] = useState<Record<string, string[]>>({});
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [now, setNow] = useState(0);
  const submitting = useRef(false);
  const clock = useRef({ server: 0, local: 0 });
  const apply = useCallback((data: unknown) => {
    const next = readStudentExam(data);
    clock.current = { server: Date.parse(next.serverNow), local: performance.now() };
    setNow(clock.current.server); setView(next);
  }, []);
  const load = useCallback(async () => {
    setError("");
    try { apply(await examRequest(`/api/student/exams/${encodeURIComponent(id)}`)); }
    catch (e) { setError(e instanceof Error ? e.message : t("loadFailed")); }
  }, [id, apply]);
  useEffect(() => {
    const start = setTimeout(() => void load(), 0);
    const tick = setInterval(() => setNow(clock.current.server + performance.now() - clock.current.local), 1000);
    return () => { clearTimeout(start); clearInterval(tick); };
  }, [load]);
  async function act(action: "start" | "submissions") {
    if (submitting.current) return;
    submitting.current = true; setBusy(true); setError("");
    try {
      const body = action === "submissions" ? JSON.stringify({ answers: Object.entries(answers).map(([questionId, answer]) => ({ questionId, answer })) }) : undefined;
      apply(await examRequest(`/api/student/exams/${encodeURIComponent(id)}/${action}`, { method: "POST", body }));
    } catch (e) {
      // 响应丢失或另一标签页已交卷时，重新读取服务端结果，不让用户误以为还能重交。
      try { apply(await examRequest(`/api/student/exams/${encodeURIComponent(id)}`)); } catch { /* 保留原始操作错误供重试 */ }
      setError(e instanceof Error ? e.message : t("saveFailed"));
    } finally { submitting.current = false; setBusy(false); }
  }
  const deadline = view?.attempt ? Date.parse(view.attempt.deadlineAt) : 0;
  const expired = !!view?.attempt && now >= deadline;
  const inWindow = !!view && view.exam.status === "PUBLISHED" && now >= Date.parse(view.exam.startAt) && now < Date.parse(view.exam.endAt);
  const locked = busy || !!view?.result || expired;
  function change(questionId: string, answer: string[]) { setAnswers(old => ({ ...old, [questionId]: answer })); }
  return <div className="mx-auto max-w-4xl space-y-5">
    <Link href="/student/exam" className="text-sm text-primary">{t("back")}</Link>
    {error && <div role="alert" className="text-destructive">{error} <Button variant="outline" onClick={() => void load()} disabled={busy}>{t("retry")}</Button></div>}
    {!view ? <p>{t("loading")}</p> : <>
      <h1 className="text-2xl font-semibold">{view.exam.title}</h1>
      <p className="whitespace-pre-wrap text-sm text-muted-foreground">{view.exam.description}</p>
      <p>{t("summary", { minutes: view.exam.durationMinutes, score: view.exam.totalScore })}</p>
      <p className="text-sm">{t("window")}: {new Date(view.exam.startAt).toLocaleString()} — {new Date(view.exam.endAt).toLocaleString()}</p>
      <p className="text-sm text-muted-foreground">{t("studentRules")}</p>
      {view.result ? <Card><CardContent className="space-y-2 py-5" role="status">
        <p className="font-semibold">{t("submitted")}</p>
        <p>{t("score")}: {view.result.score ?? t("pending")} / {view.exam.totalScore}</p>
        <p className="text-sm">{new Date(view.result.submittedAt).toLocaleString()}</p>
      </CardContent></Card> : view.attempt ? <p role="status" className={expired ? "text-destructive" : "font-semibold"}>
        {expired ? t("expired") : t("remaining", { seconds: Math.max(0, Math.ceil((deadline - now) / 1000)) })}
      </p> : <Button disabled={busy || !inWindow} onClick={() => void act("start")}>{inWindow ? t("start") : t("outsideWindow")}</Button>}
      {view.questions.map((q, i) => {
        const result = view.result?.answers.find(a => a.questionId === q.id);
        const value = result?.answer ?? answers[q.id] ?? [];
        return <Card key={q.id}><CardContent className="space-y-3 py-5">
          <h2 className="whitespace-pre-wrap font-medium">{i + 1}. {q.stem} ({q.score})</h2>
          <p className="text-xs text-muted-foreground">{t(`types.${q.type}`)}</p>
          {q.type === "MULTIPLE_CHOICE" ? <Checkbox.Group aria-label={q.stem} disabled={locked} value={value} onChange={next => change(q.id, next.map(String))}>
            <Space orientation="vertical">{q.options.map((option,index)=><Checkbox key={index} value={String(index)}>{index + 1}. {option}</Checkbox>)}</Space>
          </Checkbox.Group> : q.type === "SINGLE_CHOICE" ? <Radio.Group aria-label={q.stem} name={q.id} disabled={locked} value={value[0]} onChange={e=>change(q.id,[e.target.value])}>
            <Space orientation="vertical">{q.options.map((option,index)=><Radio key={index} value={String(index)}>{index + 1}. {option}</Radio>)}</Space>
          </Radio.Group> : q.type === "TRUE_FALSE" ? <Radio.Group aria-label={q.stem} name={q.id} disabled={locked} value={value[0]} onChange={e=>change(q.id,[e.target.value])}
            options={["true","false"].map(v=>({value:v,label:t(v)}))}/>
          : q.type === "FILL_BLANK" ? <label className="block space-y-1"><span className="text-sm">{t("fillHint")}</span><Input aria-label={t("answer")}
            disabled={locked} value={value.join(" | ")} onChange={e => change(q.id, e.target.value.split("|").map(v => v.trim()))} /></label>
          : <TextareaField aria-label={t("answer")} className="min-h-32 w-full rounded-md border p-3" maxLength={10000} disabled={locked}
            value={value[0] ?? ""} onChange={e => change(q.id, [e.target.value])} />}
          {result && <p>{t("score")}: {result.score ?? t("pending")}</p>}
        </CardContent></Card>;
      })}
      {view.attempt && !view.result && <Button disabled={locked || !inWindow} onClick={() => void act("submissions")}>{busy ? t("saving") : t("submit")}</Button>}
    </>}
  </div>;
}
