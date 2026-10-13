"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { ApplicationDetailView } from "@/components/student/application-detail";
import { APPLICATION_CATEGORIES, applicationJson, readApplicationDetail, type ApplicationDetail } from "@/lib/applications";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Admin.applications");
const ts = getTranslations("Student.applications");
const pageSize = 20;

export function AdminApplicationsContent() {
  const [items, setItems] = useState<ApplicationDetail[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [status, setStatus] = useState("PENDING");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selected, setSelected] = useState<ApplicationDetail | null>(null);
  const [comment, setComment] = useState("");
  const [decision, setDecision] = useState("APPROVED");
  const [busy, setBusy] = useState(false);
  const [reviewError, setReviewError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const sending = useRef(false);
  const generation = useRef({ value: 0 });

  const load = useCallback(async () => {
    const version = ++generation.current.value;
    setLoading(true); setError(null);
    try {
      const body = await applicationJson(await fetch(`/api/admin/applications?${new URLSearchParams({ status, page: String(page), pageSize: String(pageSize) })}`, { cache: "no-store" })) as { items?: unknown; total?: unknown } | null;
      if (!body || !Array.isArray(body.items) || typeof body.total !== "number") throw new Error(ts("invalidResponse"));
      const rows = body.items.map(readApplicationDetail);
      if (version !== generation.current.value) return;
      // 审批后当前筛选页可能不再存在，回到最后一个有效页。
      if (page > 1 && rows.length === 0) { setPage(Math.max(1, Math.ceil(body.total / pageSize))); return; }
      setItems(rows); setTotal(body.total);
    } catch (caught) { if (version === generation.current.value) setError(caught instanceof Error ? caught.message : ts("loadFailed")); }
    finally { if (version === generation.current.value) setLoading(false); }
  }, [page, status, setPage]);

  useEffect(() => {
    const tracker = generation.current;
    const timer = window.setTimeout(() => void load(), 0);
    return () => { window.clearTimeout(timer); tracker.value++; };
  }, [load]);

  return <div className="mx-auto max-w-5xl space-y-5">
    <h1 className="text-2xl font-bold">{t("title")}</h1>
    <p className="text-sm text-muted-foreground">{ts("fulfillmentNote")}</p>
    <div className="flex flex-wrap items-center gap-3">
      <label className="flex items-center gap-2">{t("statusLabel")}<select className="rounded-md border bg-background p-2" value={status} disabled={busy} onChange={event => { setStatus(event.target.value); setPage(1); setSelected(null); setNotice(null); }}>
        <option value="">{ts("filter.all")}</option>
        {["PENDING", "APPROVED", "REJECTED"].map(value => <option key={value} value={value}>{ts(`status.${value.toLowerCase()}`)}</option>)}
      </select></label>
      <Button variant="outline" disabled={loading || busy} onClick={() => void load()}>{t("refresh")}</Button>
    </div>
    {notice && <p role="status" className="text-primary">{notice}</p>}
    {selected && <Card><CardContent className="space-y-4 py-5">
      <div className="flex items-center justify-between gap-4"><h2 className="font-semibold break-words">{selected.title}</h2><Button variant="outline" disabled={busy} onClick={() => setSelected(null)}>{ts("close")}</Button></div>
      <p className="text-sm">{t("student")}: {selected.studentName} · {ts(`status.${selected.status.toLowerCase()}`)}</p>
      <ApplicationDetailView item={selected} />
      {selected.status === "PENDING" && <form className="space-y-3" onSubmit={async event => {
        event.preventDefault();
        if (sending.current) return;
        sending.current = true; setBusy(true); setReviewError(null); setNotice(null);
        try {
          const response = await fetch(`/api/admin/applications/${selected.id}/review`, {
            method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ decision, comment }),
          });
          if (response.status === 409) {
            setSelected(null); setNotice(t("conflict")); await load(); return;
          }
          setSelected(readApplicationDetail(await applicationJson(response)));
          setNotice(t("reviewed")); await load();
        } catch (caught) { setReviewError(caught instanceof Error ? caught.message : ts("requestFailed")); }
        finally { sending.current = false; setBusy(false); }
      }}>
        <label className="block space-y-2"><span>{t("decision")}</span><select className="w-full rounded-md border bg-background p-2" disabled={busy} value={decision} onChange={event => setDecision(event.target.value)}>
          <option value="APPROVED">{ts("status.approved")}</option><option value="REJECTED">{ts("status.rejected")}</option>
        </select></label>
        <label className="block space-y-2"><span>{ts("reviewComment")}</span><textarea className="w-full rounded-md border bg-background p-3" required maxLength={2000} rows={3} value={comment} disabled={busy} onChange={event => setComment(event.target.value)} /></label>
        <p className="text-sm text-muted-foreground">{t("finalDecision")}</p>
        {reviewError && <p role="alert" className="text-destructive">{reviewError}</p>}
        <Button type="submit" disabled={busy}>{t(busy ? "submitting" : "submitReview")}</Button>
      </form>}
    </CardContent></Card>}
    {loading ? <p role="status">{ts("loading")}</p> : error ? <div role="alert" className="space-y-2 text-destructive"><p>{error}</p><Button variant="outline" onClick={() => void load()}>{ts("retry")}</Button></div> : items.length === 0 ? <p className="py-12 text-center text-muted-foreground">{ts("empty")}</p> : <div className="space-y-3">
      {items.map(item => <Card key={item.id}><CardContent className="flex flex-wrap items-center justify-between gap-3 py-4">
        <div className="min-w-0 flex-1"><h2 className="break-words font-medium">{item.title}</h2><p className="text-sm text-muted-foreground">{item.studentName} · {ts(APPLICATION_CATEGORIES[item.category])} · {ts(`status.${item.status.toLowerCase()}`)}</p><p className="text-xs text-muted-foreground">{new Date(item.createdAt).toLocaleString("zh-CN")}</p></div>
        <Button variant="outline" disabled={busy} onClick={() => { setSelected(item); setComment(""); setDecision("APPROVED"); setReviewError(null); setNotice(null); }}>{t(item.status === "PENDING" ? "review" : "view")}</Button>
      </CardContent></Card>)}
    </div>}
    {!error && <div className="flex items-center justify-between gap-3 text-sm"><span>{t("pagination", { page, total })}</span><div className="flex gap-2"><Button variant="outline" disabled={loading || busy || page <= 1} onClick={() => { setPage(page - 1); setSelected(null); }}>{t("previous")}</Button><Button variant="outline" disabled={loading || busy || page * pageSize >= total} onClick={() => { setPage(page + 1); setSelected(null); }}>{t("next")}</Button></div></div>}
  </div>;
}
