"use client";

import { useMemo, useRef, useState } from "react";
import { Save, UserRound, Link2, Upload, KeyRound } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { getIdentityOptions, providerLabel } from "@/lib/auth/user-display";

type ExternalProfileForm = {
  identityId: string;
  providerLabel: string;
  identityNumber: string;
  schoolName: string;
  collegeName: string;
  majorName: string;
};

type ProfileForm = {
  displayNameZh: string;
  displayNameEn: string;
  avatarUrl: string;
  mobile: string;
  email: string;
  departmentInfo: string;
  identityNumber: string;
  schoolName: string;
  collegeName: string;
  majorName: string;
  activeIdentityId: string;
  externalProfiles: ExternalProfileForm[];
};

type PasswordForm = {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
};

export function AccountProfileSettings({ identity }: { identity: AuthenticatedIdentity | null }) {
  const initialForm = useMemo<ProfileForm>(() => ({
    displayNameZh: identity?.profile?.displayNameZh ?? "",
    displayNameEn: identity?.profile?.displayNameEn ?? "",
    avatarUrl: identity?.profile?.avatarUrl ?? "",
    mobile: identity?.profile?.mobile ?? "",
    email: identity?.profile?.email ?? "",
    departmentInfo: identity?.profile?.departmentInfo ?? "",
    identityNumber: identity?.profile?.identityNumber ?? "",
    schoolName: identity?.profile?.schoolName ?? "",
    collegeName: identity?.profile?.collegeName ?? "",
    majorName: identity?.profile?.majorName ?? "",
    activeIdentityId: identity?.profile?.activeIdentityId ?? "profile",
    externalProfiles: (identity?.externalIdentities ?? [])
      .filter((item) => item.status !== "UNBOUND")
      .map((item) => ({
        identityId: item.id,
        providerLabel: providerLabel(item.provider, item.displayLabel),
        identityNumber: item.identityNumber ?? item.employeeNo ?? "",
        schoolName: item.schoolName ?? "",
        collegeName: item.collegeName ?? "",
        majorName: item.majorName ?? "",
      })),
  }), [identity]);
  const [form, setForm] = useState<ProfileForm>(initialForm);
  const [saving, setSaving] = useState(false);
  const [savingPassword, setSavingPassword] = useState(false);
  const [uploadingAvatar, setUploadingAvatar] = useState(false);
  const [passwordForm, setPasswordForm] = useState<PasswordForm>({
    currentPassword: "",
    newPassword: "",
    confirmPassword: "",
  });
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const avatarInputRef = useRef<HTMLInputElement | null>(null);
  const passwordConfigured = identity?.passwordConfigured !== false;
  const identityOptions = getIdentityOptions({
    ...(identity ?? {
      userId: "",
      username: "",
      roles: [],
      status: "ACTIVE",
    }),
    profile: {
      ...identity?.profile,
      identityNumber: form.identityNumber,
      schoolName: form.schoolName,
      collegeName: form.collegeName,
      majorName: form.majorName,
      activeIdentityId: form.activeIdentityId,
    },
    externalIdentities: (identity?.externalIdentities ?? []).map((item) => {
      const profile = form.externalProfiles.find((entry) => entry.identityId === item.id);
      return {
        ...item,
        identityNumber: profile?.identityNumber ?? item.identityNumber,
        schoolName: profile?.schoolName ?? item.schoolName,
        collegeName: profile?.collegeName ?? item.collegeName,
        majorName: profile?.majorName ?? item.majorName,
      };
    }),
  });

  function update<K extends keyof ProfileForm>(key: K, value: ProfileForm[K]) {
    setForm((current) => ({ ...current, [key]: value }));
  }

  function updatePasswordField<K extends keyof PasswordForm>(key: K, value: PasswordForm[K]) {
    setPasswordForm((current) => ({ ...current, [key]: value }));
  }

  async function uploadAvatar(file: File) {
    setUploadingAvatar(true);
    setMessage("");
    setError("");
    try {
      const data = new FormData();
      data.set("avatar", file);
      const response = await fetch("/api/auth/avatar", {
        method: "POST",
        credentials: "include",
        body: data,
      });
      const body = await response.json().catch(() => ({ message: "头像上传失败。" }));
      if (!response.ok || typeof body.avatarUrl !== "string") {
        throw new Error(body.message ?? "头像上传失败。");
      }
      update("avatarUrl", body.avatarUrl);
      setMessage("头像已上传，请保存账号资料。");
    } catch (err) {
      setError(err instanceof Error ? err.message : "头像上传失败。");
    } finally {
      setUploadingAvatar(false);
      if (avatarInputRef.current) {
        avatarInputRef.current.value = "";
      }
    }
  }

  async function save() {
    setSaving(true);
    setMessage("");
    setError("");
    try {
      const response = await fetch("/api/auth/me", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({
          displayNameZh: form.displayNameZh,
          displayNameEn: form.displayNameEn,
          avatarUrl: form.avatarUrl,
          mobile: form.mobile,
          email: form.email,
          departmentInfo: form.departmentInfo,
          identityNumber: form.identityNumber,
          schoolName: form.schoolName,
          collegeName: form.collegeName,
          majorName: form.majorName,
          activeIdentityId: form.activeIdentityId,
        }),
      });
      const body = await response.json().catch(() => ({ message: "保存账号资料失败。" }));
      if (!response.ok) {
        throw new Error(body.message ?? "保存账号资料失败。");
      }
      setMessage("账号资料已保存。");
    } catch (err) {
      setError(err instanceof Error ? err.message : "保存账号资料失败。");
    } finally {
      setSaving(false);
    }
  }

  async function savePassword() {
    setSavingPassword(true);
    setMessage("");
    setError("");
    try {
      if (passwordConfigured && !passwordForm.currentPassword) {
        throw new Error("当前密码不能为空。");
      }
      if (!passwordForm.newPassword) {
        throw new Error("新密码不能为空。");
      }
      if (passwordForm.newPassword.length < 6) {
        throw new Error("新密码长度不能少于 6 位。");
      }
      if (passwordForm.newPassword !== passwordForm.confirmPassword) {
        throw new Error("两次输入的新密码不一致。");
      }
      const response = await fetch("/api/auth/me/password", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({
          currentPassword: passwordConfigured ? passwordForm.currentPassword : "",
          newPassword: passwordForm.newPassword,
        }),
      });
      const body = await response.json().catch(() => ({ message: "修改密码失败。" }));
      if (!response.ok) {
        throw new Error(body.message ?? "修改密码失败。");
      }
      setPasswordForm({
        currentPassword: "",
        newPassword: "",
        confirmPassword: "",
      });
      setMessage(passwordConfigured ? "密码已修改。" : "登录密码已设置。");
    } catch (err) {
      setError(err instanceof Error ? err.message : "修改密码失败。");
    } finally {
      setSavingPassword(false);
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <UserRound className="size-4 text-primary" />
          账号资料与展示身份
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-5">
        <div className="flex flex-wrap items-center gap-4 rounded-lg border p-4">
          <Avatar className="size-16 text-lg">
            <AvatarImage src={form.avatarUrl} alt={form.displayNameZh || form.displayNameEn || "用户头像"} />
            <AvatarFallback>{(form.displayNameZh || form.displayNameEn || identity?.username || "用").trim().slice(0, 1)}</AvatarFallback>
          </Avatar>
          <div className="flex flex-wrap items-center gap-2">
            <input
              ref={avatarInputRef}
              type="file"
              accept="image/png,image/jpeg,image/webp,image/gif"
              className="hidden"
              onChange={(event) => {
                const file = event.target.files?.[0];
                if (file) {
                  void uploadAvatar(file);
                }
              }}
            />
            <Button
              type="button"
              variant="outline"
              className="gap-2"
              disabled={uploadingAvatar}
              onClick={() => avatarInputRef.current?.click()}
            >
              <Upload className="size-4" />
              {uploadingAvatar ? "上传中..." : "上传头像"}
            </Button>
          </div>
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="中文姓名">
            <Input value={form.displayNameZh} onChange={(event) => update("displayNameZh", event.target.value)} />
          </Field>
          <Field label="英文姓名">
            <Input value={form.displayNameEn} onChange={(event) => update("displayNameEn", event.target.value)} />
          </Field>
          <Field label="手机号">
            <Input value={form.mobile} onChange={(event) => update("mobile", event.target.value)} />
          </Field>
          <Field label="邮箱">
            <Input value={form.email} onChange={(event) => update("email", event.target.value)} />
          </Field>
          <Field label="部门/备注">
            <Input value={form.departmentInfo} onChange={(event) => update("departmentInfo", event.target.value)} />
          </Field>
        </div>

        <div className="rounded-lg border p-4">
          <div className="mb-3 flex items-center justify-between gap-3">
            <div>
              <p className="text-sm font-medium">账号资料</p>
              <p className="text-xs text-muted-foreground">用于手动补充或覆盖第三方账号无法提供的信息。</p>
            </div>
            <Badge variant="secondary">自定义</Badge>
          </div>
          <IdentityFields
            identityNumber={form.identityNumber}
            schoolName={form.schoolName}
            collegeName={form.collegeName}
            majorName={form.majorName}
            onChange={(key, value) => update(key, value)}
          />
        </div>

        {form.externalProfiles.length > 0 && (
          <div className="space-y-3">
            <div className="flex items-center gap-2">
              <Link2 className="size-4 text-primary" />
              <p className="text-sm font-medium">第三方身份资料</p>
            </div>
            {form.externalProfiles.map((profile) => (
              <div key={profile.identityId} className="rounded-lg border p-4">
                <div className="mb-3 flex items-center justify-between gap-3">
                  <p className="text-sm font-medium">{profile.providerLabel}</p>
                  <Badge variant="outline">已绑定</Badge>
                </div>
                <ReadOnlyIdentityFields
                  identityNumber={profile.identityNumber}
                  schoolName={profile.schoolName}
                  collegeName={profile.collegeName}
                  majorName={profile.majorName}
                />
              </div>
            ))}
          </div>
        )}

        <div className="space-y-2">
          <p className="text-sm font-medium">当前展示单位</p>
          <div className="grid gap-2 sm:grid-cols-2">
            {identityOptions.map((option) => (
              <button
                key={option.id}
                type="button"
                onClick={() => update("activeIdentityId", option.id)}
                className={`rounded-lg border px-3 py-2 text-left transition-colors ${
                  form.activeIdentityId === option.id ? "border-primary bg-primary/5" : "border-border hover:bg-accent"
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-sm font-medium">{option.schoolName || option.providerLabel}</span>
                  <Badge variant={form.activeIdentityId === option.id ? "default" : "outline"} className="text-[10px]">
                    {option.providerLabel}
                  </Badge>
                </div>
                <p className="mt-1 text-xs text-muted-foreground">
                  {[option.identityNumber, option.collegeName || option.majorName].filter(Boolean).join(" · ") || "未填写学工号/院系"}
                </p>
              </button>
            ))}
          </div>
        </div>

        {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
        {message && <p className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm text-emerald-700">{message}</p>}

        <Button type="button" className="gap-2" onClick={() => void save()} disabled={saving}>
          <Save className="size-4" />
          {saving ? "保存中..." : "保存账号资料"}
        </Button>

        <div className="rounded-lg border p-4">
          <div className="mb-3 flex items-center gap-2">
            <KeyRound className="size-4 text-primary" />
            <div>
              <p className="text-sm font-medium">{passwordConfigured ? "修改登录密码" : "设置登录密码"}</p>
              <p className="text-xs text-muted-foreground">
                {passwordConfigured ? "需要验证当前密码，修改后请使用新密码登录。" : "邮箱注册账号还没有密码，设置后可使用邮箱和密码登录。"}
              </p>
            </div>
          </div>
          <div className="grid gap-4 sm:grid-cols-3">
            {passwordConfigured && (
              <Field label="当前密码">
                <Input
                  type="password"
                  value={passwordForm.currentPassword}
                  onChange={(event) => updatePasswordField("currentPassword", event.target.value)}
                />
              </Field>
            )}
            <Field label="新密码">
              <Input
                type="password"
                value={passwordForm.newPassword}
                onChange={(event) => updatePasswordField("newPassword", event.target.value)}
              />
            </Field>
            <Field label="确认新密码">
              <Input
                type="password"
                value={passwordForm.confirmPassword}
                onChange={(event) => updatePasswordField("confirmPassword", event.target.value)}
              />
            </Field>
          </div>
          <Button
            type="button"
            variant="outline"
            className="mt-4 gap-2"
            onClick={() => void savePassword()}
            disabled={savingPassword}
          >
            <KeyRound className="size-4" />
            {savingPassword ? "保存中..." : passwordConfigured ? "修改密码" : "设置密码"}
          </Button>
        </div>
      </CardContent>
    </Card>
  );
}

function ReadOnlyIdentityFields({
  identityNumber,
  schoolName,
  collegeName,
  majorName,
}: {
  identityNumber: string;
  schoolName: string;
  collegeName: string;
  majorName: string;
}) {
  const items = [
    { label: "学工号", value: identityNumber },
    { label: "组织", value: schoolName },
    { label: "部门", value: collegeName },
    { label: "专业/方向", value: majorName },
  ];

  return (
    <div className="grid gap-3 sm:grid-cols-2">
      {items.map((item) => (
        <div key={item.label} className="min-w-0 rounded-md bg-muted/40 px-3 py-2">
          <p className="text-xs text-muted-foreground">{item.label}</p>
          <p className="mt-0.5 whitespace-normal break-words text-sm font-medium">{item.value || "未同步"}</p>
        </div>
      ))}
    </div>
  );
}

function IdentityFields({
  identityNumber,
  schoolName,
  collegeName,
  majorName,
  onChange,
}: {
  identityNumber: string;
  schoolName: string;
  collegeName: string;
  majorName: string;
  onChange: (key: "identityNumber" | "schoolName" | "collegeName" | "majorName", value: string) => void;
}) {
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <Field label="学工号">
        <Input value={identityNumber} onChange={(event) => onChange("identityNumber", event.target.value)} />
      </Field>
      <Field label="学校">
        <Input value={schoolName} onChange={(event) => onChange("schoolName", event.target.value)} />
      </Field>
      <Field label="院系">
        <Input value={collegeName} onChange={(event) => onChange("collegeName", event.target.value)} />
      </Field>
      <Field label="专业/方向">
        <Input value={majorName} onChange={(event) => onChange("majorName", event.target.value)} />
      </Field>
    </div>
  );
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <label className="space-y-1.5">
      <span className="text-sm font-medium">{label}</span>
      {children}
    </label>
  );
}
