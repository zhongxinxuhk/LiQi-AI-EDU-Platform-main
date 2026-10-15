"use client";
import { useRef, useState } from "react";
import { Alert, Button, Form, Input, Select, Space, Typography } from "antd";
import { APPLICATION_CATEGORIES, applicationJson } from "@/lib/applications";
import { getTranslations } from "@/lib/static-translations";
const t = getTranslations("Student.applications");
export function ApplicationCreateForm({ onCreated, onCancel }: { onCreated: () => void; onCancel: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const sending = useRef(false);
  return <Form layout="vertical" disabled={busy} initialValues={{ category: Object.keys(APPLICATION_CATEGORIES)[0] }}
    onFinish={async (values: { title: string; category: string; detail: string }) => {
      if (sending.current) return;
      sending.current = true; setBusy(true); setError(null);
      try {
        await applicationJson(await fetch("/api/student/applications", {
          method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(values),
        })); onCreated();
      } catch (e) { setError(e instanceof Error ? e.message : t("requestFailed")); }
      finally { sending.current = false; setBusy(false); }
    }}>
    <Form.Item label={t("titleLabel")} name="title" rules={[{ required: true, whitespace: true, max: 200 }]}><Input maxLength={200}/></Form.Item>
    <Form.Item label={t("categoryLabel")} name="category" rules={[{ required: true }]}><Select options={Object.entries(APPLICATION_CATEGORIES).map(([value,key]) => ({ value, label: t(key) }))}/></Form.Item>
    <Form.Item label={t("detailLabel")} name="detail" rules={[{ required: true, whitespace: true, max: 5000 }]}><Input.TextArea rows={5} maxLength={5000} showCount /></Form.Item>
    <Typography.Paragraph type="secondary">{t("fulfillmentNote")}</Typography.Paragraph>
    {error && <Alert type="error" showIcon title={error} className="mb-4" />}
    <Space><Button type="primary" htmlType="submit" loading={busy}>{t(busy ? "submitting" : "submit")}</Button><Button disabled={busy} onClick={onCancel}>{t("cancel")}</Button></Space>
  </Form>;
}
