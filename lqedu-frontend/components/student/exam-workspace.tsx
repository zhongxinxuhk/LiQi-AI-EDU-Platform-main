"use client";
import { TextareaField } from "@/components/ui/form-controls";
import { Alert, Radio, Checkbox, Space } from "antd";
import { Link } from "@/lib/navigation";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { getTranslations } from "@/lib/static-translations";
import { useExamAttempt } from "./use-exam-attempt";
const t = getTranslations("ExamWorkflow");

export function ExamWorkspace({ id }: { id: string }) {
  const { view, answers, error, busy, now, saveState, saveError, load, save, change, act, hasUnsavedChanges } = useExamAttempt(id);
  const deadline = view?.attempt ? Date.parse(view.attempt.deadlineAt) : 0;
  const expired = !!view?.attempt && now >= deadline;
  const inWindow = !!view && view.exam.status === "PUBLISHED" && now >= Date.parse(view.exam.startAt) && now < Date.parse(view.exam.endAt);
  const locked = busy || !!view?.result || expired || saveState === "conflict";
  const saveText = { saved: "draftSaved", dirty: "draftDirty", saving: "draftSaving", failed: "draftFailed", conflict: "draftConflict" }[saveState];
  return <div className="mx-auto max-w-4xl space-y-5">
    <Link href="/student/exam" className="text-sm text-primary" onClick={event => {
      if (hasUnsavedChanges() && !window.confirm(t("leaveUnsaved"))) event.preventDefault();
    }}>{t("back")}</Link>
    {error && <div role="alert" className="text-destructive">{error} <Button variant="outline" onClick={() => {
      if (!hasUnsavedChanges() || window.confirm(t("leaveUnsaved"))) void load();
    }} disabled={busy}>{t("retry")}</Button></div>}
    {!view ? <p>{t("loading")}</p> : <>
      <h1 className="text-2xl font-semibold">{view.exam.title}</h1>
      <p className="whitespace-pre-wrap text-sm text-muted-foreground">{view.exam.description}</p>
      <p>{t("summary", { minutes: view.exam.durationMinutes, score: view.exam.totalScore })}</p>
      <p className="text-sm">{t("window")}: {new Date(view.exam.startAt).toLocaleString()} — {new Date(view.exam.endAt).toLocaleString()}</p>
      <p className="text-sm text-muted-foreground">{t("studentRules")}</p>
      {view.result ? <Card><CardContent className="space-y-2 py-5" role="status">
        <p className="font-semibold">{t("submitted")}</p>
        <p>{t(view.result.submissionSource === "TIMEOUT" ? "timeoutSubmitted" : "manualSubmitted")}</p>
        <p>{t("score")}: {view.result.score ?? t("pending")} / {view.exam.totalScore}</p>
        <p className="text-sm">{new Date(view.result.submittedAt).toLocaleString()}</p>
      </CardContent></Card> : view.attempt ? <p role="status" className={expired ? "text-destructive" : "font-semibold"}>
        {expired ? t(view.attempt.autoSubmitEnabled ? "expired" : "legacyExpired") : t("remaining", { seconds: Math.max(0, Math.ceil((deadline - now) / 1000)) })}
      </p> : <Button disabled={busy || !inWindow} onClick={() => void act("start")}>{inWindow ? t("start") : t("outsideWindow")}</Button>}
      {view.attempt && !view.result && !view.attempt.autoSubmitEnabled && !expired && <Alert type="warning" showIcon title={t("legacyAttempt")} />}
      {view.attempt && !view.result && <div role="status" aria-live="polite">
        <Alert showIcon type={saveState === "failed" || saveState === "conflict" ? "warning" : saveState === "saved" ? "success" : "info"}
          title={t(saveText)} description={saveState === "failed" ? saveError : view.draft?.savedAt ? new Date(view.draft.savedAt).toLocaleTimeString() : undefined}
          action={saveState === "conflict" ? <Button variant="outline" disabled={busy} onClick={() => void load()}>{t("reloadDraft")}</Button>
            : saveState === "failed" && !expired ? <Button variant="outline" disabled={busy} onClick={() => void save()}>{t("draftRetry")}</Button> : undefined} />
      </div>}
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
