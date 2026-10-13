"use client";

import { useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { APPLICATION_CATEGORIES, applicationJson } from "@/lib/applications";
import { getTranslations } from "@/lib/static-translations";

export function ApplicationCreateForm({ onCreated, onCancel }: { onCreated: () => void; onCancel: () => void }) {
  const t = getTranslations("Student.applications");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const sending = useRef(false);
  return <form className="space-y-4 rounded-xl border bg-card p-5" onSubmit={async event => {
    event.preventDefault();
    if (sending.current) return;
    const data = new FormData(event.currentTarget);
    sending.current = true;
    setBusy(true); setError(null);
    try {
      await applicationJson(await fetch("/api/student/applications", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ title: data.get("title"), category: data.get("category"), detail: data.get("detail") }),
      }));
      onCreated();
    } catch (caught) { setError(caught instanceof Error ? caught.message : t("requestFailed")); }
    finally { sending.current = false; setBusy(false); }
  }}>
    <label className="block space-y-2"><span>{t("titleLabel")}</span><Input name="title" required maxLength={200} disabled={busy} /></label>
    <label className="block space-y-2"><span>{t("categoryLabel")}</span><select name="category" disabled={busy} className="w-full rounded-md border bg-background p-2">
      {Object.entries(APPLICATION_CATEGORIES).map(([value, key]) => <option key={value} value={value}>{t(key)}</option>)}
    </select></label>
    <label className="block space-y-2"><span>{t("detailLabel")}</span><textarea name="detail" required maxLength={5000} rows={5} disabled={busy} className="w-full rounded-md border bg-background p-3" /></label>
    <p className="text-sm text-muted-foreground">{t("fulfillmentNote")}</p>
    {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
    <div className="flex gap-2"><Button type="submit" disabled={busy}>{t(busy ? "submitting" : "submit")}</Button><Button type="button" variant="outline" disabled={busy} onClick={onCancel}>{t("cancel")}</Button></div>
  </form>;
}
