"use client";
import { useCallback, useEffect, useRef, useState } from "react";
import { examRequest, readExamDraft, readStudentExam, sameExamAnswers, type ExamDraft, type StudentExam } from "@/lib/exams";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("ExamWorkflow");
type SaveState = "saved" | "dirty" | "saving" | "failed" | "conflict";

export function useExamAttempt(id: string) {
  const url = `/api/student/exams/${encodeURIComponent(id)}`;
  const [view, setView] = useState<StudentExam | null>(null);
  const [answers, setAnswers] = useState<Record<string, string[]>>({});
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [now, setNow] = useState(0);
  const [saveState, setSaveState] = useState<SaveState>("saved");
  const [saveError, setSaveError] = useState("");
  const current = useRef<StudentExam | null>(null);
  const local = useRef<Record<string, string[]>>({});
  const edits = useRef(0), savedEdits = useRef(0), revision = useRef(0);
  const conflict = useRef(false), acting = useRef(false), polling = useRef(false);
  const saving = useRef<Promise<void> | null>(null);
  const retryAt = useRef(0);
  const clock = useRef({ server: 0, local: 0 });
  const serverNow = useCallback(() => clock.current.server + performance.now() - clock.current.local, []);
  const apply = useCallback((next: StudentExam, restore = false) => {
    clock.current = { server: Date.parse(next.serverNow), local: performance.now() };
    current.current = next; setNow(clock.current.server); setView(next);
    if (restore || next.result) {
      local.current = Object.fromEntries((next.result?.answers ?? next.draft?.answers ?? []).map(a => [a.questionId, a.answer]));
      setAnswers(local.current); revision.current = next.draft?.revision ?? 0;
      edits.current = 0; savedEdits.current = 0; conflict.current = false; retryAt.current = 0;
      setSaveState("saved"); setSaveError("");
    }
  }, []);
  const load = useCallback(async () => {
    if (acting.current || saving.current) return;
    acting.current = true; setBusy(true); setError("");
    try { apply(readStudentExam(await examRequest(url)), true); }
    catch (e) { setError(e instanceof Error ? e.message : t("loadFailed")); }
    finally { acting.current = false; setBusy(false); }
  }, [url, apply]);
  const save = useCallback((): Promise<void> => {
    if (saving.current) return saving.current;
    const currentView = current.current;
    if (acting.current || conflict.current || !currentView?.attempt || currentView.result || edits.current === savedEdits.current
      || serverNow() >= Date.parse(currentView.attempt.deadlineAt)) return Promise.resolve();
    const baseRevision = revision.current, edit = edits.current;
    const snapshot = Object.entries(local.current).map(([questionId, answer]) => ({ questionId, answer }));
    const accepted = (draft: ExamDraft) => {
      revision.current = draft.revision; savedEdits.current = edit; retryAt.current = 0;
      if (current.current) {
        current.current = { ...current.current, draft, attempt: current.current.attempt ? { ...current.current.attempt, autoSubmitEnabled: true } : null };
        setView(current.current);
      }
      setSaveState(edits.current === edit ? "saved" : "dirty"); setSaveError("");
    };
    setSaveState("saving");
    saving.current = (async () => {
      try {
        const draft = readExamDraft(await examRequest(`${url}/draft`, { method: "PUT", body: JSON.stringify({ revision: baseRevision, answers: snapshot }) }));
        if (draft.revision !== baseRevision + 1 || !sameExamAnswers(draft.answers, snapshot)) throw new Error(t("invalid"));
        accepted(draft);
      } catch (error) {
        // 写入成功但响应丢失时，只认领版本和内容均匹配的那一次写入。
        try {
          const recovered = readStudentExam(await examRequest(url));
          apply(recovered);
          if (recovered.result) return;
          if (recovered.draft?.revision === baseRevision + 1 && sameExamAnswers(recovered.draft.answers, snapshot)) {
            accepted(recovered.draft); return;
          }
          if (recovered.draft && recovered.draft.revision !== baseRevision) {
            conflict.current = true; setSaveState("conflict"); return;
          }
        } catch { /* 保留本地修改，下次重试同一版本。 */ }
        retryAt.current = performance.now() + 5000; setSaveState("failed");
        setSaveError(error instanceof Error ? error.message : t("saveFailed"));
      } finally { saving.current = null; }
    })();
    return saving.current;
  }, [url, apply, serverNow]);
  useEffect(() => {
    const initial = setTimeout(() => void load(), 0);
    let nextPoll = 0;
    const tick = setInterval(() => {
      const time = serverNow(); setNow(time);
      if (performance.now() >= retryAt.current) void save();
      const latest = current.current;
      if (latest?.attempt?.autoSubmitEnabled && !latest.result && time >= Date.parse(latest.attempt.deadlineAt)
        && !polling.current && !acting.current && !saving.current && performance.now() >= nextPoll) {
        polling.current = true; nextPoll = performance.now() + 3000;
        void examRequest(url).then(data => { apply(readStudentExam(data)); setError(""); })
          .catch(e => setError(e instanceof Error ? e.message : t("loadFailed")))
          .finally(() => { polling.current = false; });
      }
    }, 1000);
    const beforeUnload = (event: BeforeUnloadEvent) => {
      if (!current.current?.result && edits.current !== savedEdits.current) { event.preventDefault(); event.returnValue = ""; }
    };
    const online = () => { retryAt.current = 0; void save(); };
    window.addEventListener("beforeunload", beforeUnload); window.addEventListener("online", online);
    return () => { clearTimeout(initial); clearInterval(tick); window.removeEventListener("beforeunload", beforeUnload); window.removeEventListener("online", online); };
  }, [url, apply, load, save, serverNow]);
  function change(questionId: string, answer: string[]) {
    local.current = { ...local.current, [questionId]: answer }; edits.current++;
    setAnswers(local.current);
    if (!conflict.current && !saving.current) setSaveState("dirty");
  }
  async function act(action: "start" | "submissions") {
    if (acting.current || conflict.current) return;
    acting.current = true; setBusy(true); setError("");
    try {
      // 等待在途保存完成再取版本，避免本页保存与交卷互相制造冲突。
      await saving.current;
      if (conflict.current || current.current?.result) return;
      const body = action === "submissions" ? JSON.stringify({ revision: revision.current,
        answers: Object.entries(local.current).map(([questionId, answer]) => ({ questionId, answer })) }) : undefined;
      apply(readStudentExam(await examRequest(`${url}/${action}`, { method: "POST", body })), true);
    } catch (e) {
      try {
        const recovered = readStudentExam(await examRequest(url));
        apply(recovered);
        if (recovered.result) return;
        if (recovered.draft && recovered.draft.revision !== revision.current) {
          conflict.current = true; setSaveState("conflict");
        }
      } catch { /* 保留原始操作错误和本地答案。 */ }
      setError(e instanceof Error ? e.message : t("saveFailed"));
    } finally { acting.current = false; setBusy(false); }
  }
  return { view, answers, error, busy, now, saveState, saveError, load, save, change, act,
    hasUnsavedChanges: () => !current.current?.result && edits.current !== savedEdits.current };
}
