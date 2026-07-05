"use client";

import { useState } from "react";
import { Link, useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import { ArrowLeft, UserPlus } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";

export default function RegisterPage() {
  const router = useRouter();
  const [form, setForm] = useState({
    username: "",
    password: "",
    displayNameZh: "",
    displayNameEn: "",
    mobile: "",
    email: "",
  });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setLoading(true);
    setError("");

    try {
      const response = await fetch("/api/auth/register", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify(form),
      });
      const body = await response.json().catch(() => ({ message: "注册失败，请稍后重试。" }));

      if (!response.ok) {
        throw new Error(body.message ?? "注册失败，请稍后重试。");
      }

      beginNavigationFeedback("register-success");
      router.replace(body.redirectTo);
    } catch (err) {
      setError(err instanceof Error ? err.message : "注册失败，请稍后重试。");
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="flex min-h-dvh items-center justify-center bg-[#fbfaf7] px-6 py-10">
      <section className="w-full max-w-xl">
        <Link href="/login" className="mb-6 inline-flex items-center gap-2 text-sm font-medium text-muted-foreground hover:text-foreground">
          <ArrowLeft className="size-4" />
          返回统一登录
        </Link>

        <div className="rounded-lg border bg-white p-6 shadow-sm">
          <div className="mb-6 flex items-center gap-3">
            <span className="flex size-11 items-center justify-center rounded-lg bg-primary/10 text-primary">
              <UserPlus className="size-5" />
            </span>
            <div>
              <h1 className="text-xl font-bold">注册学生账号</h1>
              <p className="mt-1 text-sm text-muted-foreground">注册成功后默认进入学生端。</p>
            </div>
          </div>

          <form className="space-y-4" onSubmit={submit}>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="账号" required>
                <Input value={form.username} onChange={(event) => setForm({ ...form, username: event.target.value })} required />
              </Field>
              <Field label="密码" required>
                <Input type="password" value={form.password} onChange={(event) => setForm({ ...form, password: event.target.value })} required />
              </Field>
              <Field label="中文姓名">
                <Input value={form.displayNameZh} onChange={(event) => setForm({ ...form, displayNameZh: event.target.value })} />
              </Field>
              <Field label="英文姓名">
                <Input value={form.displayNameEn} onChange={(event) => setForm({ ...form, displayNameEn: event.target.value })} />
              </Field>
              <Field label="手机号">
                <Input value={form.mobile} onChange={(event) => setForm({ ...form, mobile: event.target.value })} />
              </Field>
              <Field label="邮箱">
                <Input type="email" value={form.email} onChange={(event) => setForm({ ...form, email: event.target.value })} />
              </Field>
            </div>

            {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

            <Button type="submit" className="w-full" disabled={loading}>
              {loading ? "注册中..." : "注册并登录"}
            </Button>
          </form>
        </div>
      </section>
    </main>
  );
}

function Field({
  label,
  required,
  children,
}: {
  label: string;
  required?: boolean;
  children: React.ReactNode;
}) {
  return (
    <label className="space-y-1.5">
      <span className="text-sm font-medium">
        {label}
        {required && <span className="text-red-600"> *</span>}
      </span>
      {children}
    </label>
  );
}
