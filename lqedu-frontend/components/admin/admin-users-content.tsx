"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import { Download, Edit, Filter, Plus, Search, Shield, Snowflake, Unlink2, Unlock } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type Role = "student" | "teacher" | "admin";

interface AdminUser {
  userId: string;
  username: string;
  roles: Role[];
  status: "ACTIVE" | "FROZEN" | string;
  externalIdentities?: Array<{
    id: string;
    provider: string;
    externalSubjectId?: string | null;
    providerUserId?: string | null;
    openId?: string | null;
    unionId?: string | null;
    tenantKey?: string | null;
    employeeNo?: string | null;
    displayLabel?: string | null;
    status?: string | null;
  }>;
  profile?: {
    displayNameZh?: string | null;
    displayNameEn?: string | null;
    mobile?: string | null;
    email?: string | null;
    departmentInfo?: string | null;
    identityNumber?: string | null;
    schoolName?: string | null;
    collegeName?: string | null;
    majorName?: string | null;
    activeIdentityId?: string | null;
  };
}

export function AdminUsersContent() {
  const t = useTranslations("Admin.users");
  const [users, setUsers] = useState<AdminUser[]>([]);
  const [query, setQuery] = useState("");
  const [loading, setLoading] = useState(true);
  const [actionUserId, setActionUserId] = useState<string | null>(null);
  const [error, setError] = useState("");

  const filteredUsers = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    if (!keyword) return users;
    return users.filter((user) => {
      const name = user.profile?.displayNameZh ?? user.profile?.displayNameEn ?? "";
      const identities = user.externalIdentities?.flatMap((identity) => [
        identity.provider,
        identity.externalSubjectId,
        identity.providerUserId,
        identity.openId,
        identity.unionId,
        identity.employeeNo,
      ]) ?? [];
      return [
        user.userId,
        user.username,
        name,
        user.profile?.email,
        user.profile?.mobile,
        user.profile?.identityNumber,
        user.profile?.schoolName,
        user.profile?.collegeName,
        user.profile?.majorName,
        ...identities,
      ]
        .filter(Boolean)
        .some((value) => String(value).toLowerCase().includes(keyword));
    });
  }, [query, users]);

  const stats = useMemo(() => {
    return {
      total: users.length,
      students: users.filter((user) => user.roles.includes("student")).length,
      teachers: users.filter((user) => user.roles.includes("teacher")).length,
      admins: users.filter((user) => user.roles.includes("admin")).length,
    };
  }, [users]);

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/admin/iam/users", { cache: "no-store", credentials: "include" });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取用户列表失败。");
      }
      setUsers(body);
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取用户列表失败。");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadUsers();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadUsers]);

  async function updateStatus(user: AdminUser, action: "freeze" | "unfreeze") {
    setActionUserId(user.userId);
    setError("");
    try {
      const response = await fetch(`/api/admin/iam/users/${user.userId}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "操作失败。");
      }
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : "操作失败。");
    } finally {
      setActionUserId(null);
    }
  }

  async function unbindIdentity(user: AdminUser, identityId: string) {
    setActionUserId(identityId);
    setError("");
    try {
      const response = await fetch(`/api/admin/iam/users/${user.userId}/external-identities/${identityId}`, {
        method: "DELETE",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "解绑外部账号失败。");
      }
      await loadUsers();
    } catch (err) {
      setError(err instanceof Error ? err.message : "解绑外部账号失败。");
    } finally {
      setActionUserId(null);
    }
  }

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" className="gap-2">
            <Download className="size-4" /> {t("import")}
          </Button>
          <Button className="gap-2">
            <Plus className="size-4" /> {t("createUser")}
          </Button>
        </div>
      </div>

      <div className="grid gap-4 sm:grid-cols-4">
        {[
          { label: t("totalUsers"), value: stats.total, color: "text-blue-600" },
          { label: t("students"), value: stats.students, color: "text-green-600" },
          { label: t("teachers"), value: stats.teachers, color: "text-purple-600" },
          { label: t("admins"), value: stats.admins, color: "text-orange-600" },
        ].map((stat) => (
          <Card key={stat.label}>
            <CardContent className="p-4 text-center">
              <p className={`text-2xl font-bold ${stat.color}`}>{loading ? "-" : stat.value}</p>
              <p className="text-xs text-muted-foreground">{stat.label}</p>
            </CardContent>
          </Card>
        ))}
      </div>

      <div className="flex gap-3">
        <div className="relative flex-1">
          <Search className="absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input value={query} onChange={(event) => setQuery(event.target.value)} placeholder={t("searchPlaceholder")} className="h-9 pl-9" />
        </div>
        <Button variant="outline" size="sm" className="gap-1">
          <Filter className="size-3" /> {t("filter")}
        </Button>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

      <Card>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full">
              <thead>
                <tr className="border-b bg-muted/50 text-left text-xs font-medium text-muted-foreground">
                  <th className="px-4 py-3">系统 UUID / 账号</th>
                  <th className="px-4 py-3">{t("table.name")}</th>
                  <th className="px-4 py-3">{t("table.role")}</th>
                  <th className="px-4 py-3">{t("table.department")}</th>
                  <th className="px-4 py-3">外部绑定</th>
                  <th className="px-4 py-3">{t("table.status")}</th>
                  <th className="px-4 py-3">联系方式</th>
                  <th className="px-4 py-3">{t("table.actions")}</th>
                </tr>
              </thead>
              <tbody>
                {filteredUsers.map((user) => {
                  const frozen = user.status === "FROZEN";
                  const name = user.profile?.displayNameZh || user.profile?.displayNameEn || user.username;
                  const boundIdentities = user.externalIdentities?.filter((identity) => identity.status !== "UNBOUND") ?? [];
                  return (
                    <tr key={user.userId} className="border-b transition-colors hover:bg-accent/50">
                      <td className="px-4 py-3 text-xs">
                        <p className="font-mono text-muted-foreground" title={user.userId}>{user.userId}</p>
                        <p className="mt-1 text-sm font-medium">{user.username}</p>
                      </td>
                      <td className="px-4 py-3 text-sm font-medium">{name}</td>
                      <td className="px-4 py-3">
                        <div className="flex flex-wrap gap-1">
                          {user.roles.map((role) => (
                            <Badge key={role} variant={role === "admin" ? "default" : role === "teacher" ? "secondary" : "outline"} className="text-[10px]">
                              {role === "student" ? t("roleStudent") : role === "teacher" ? t("roleTeacher") : t("roleAdmin")}
                            </Badge>
                          ))}
                        </div>
                      </td>
                      <td className="px-4 py-3 text-sm text-muted-foreground">
                        <p className="font-medium text-foreground">{user.profile?.schoolName ?? "-"}</p>
                        <p className="text-xs">{user.profile?.collegeName ?? user.profile?.departmentInfo ?? "-"}</p>
                        <p className="text-xs">{user.profile?.identityNumber ? `学工号：${user.profile.identityNumber}` : "学工号：-"}</p>
                      </td>
                      <td className="px-4 py-3 text-xs text-muted-foreground">
                        {boundIdentities.length > 0 ? (
                          <div className="space-y-2">
                            {boundIdentities.map((identity) => (
                              <div key={identity.id} className="rounded-md border border-border bg-background px-2 py-1.5">
                                <div className="flex items-center justify-between gap-2">
                                  <span className="font-medium text-foreground">{identity.displayLabel || identity.provider}</span>
                                  <Button
                                    variant="ghost"
                                    size="icon"
                                    className="size-6 text-muted-foreground hover:text-destructive"
                                    disabled={actionUserId === identity.id}
                                    onClick={() => void unbindIdentity(user, identity.id)}
                                    title="解绑外部账号"
                                  >
                                    <Unlink2 className="size-3.5" />
                                  </Button>
                                </div>
                                {identity.provider === "feishu" && (
                                  <div className="mt-1 space-y-0.5 font-mono">
                                    <p>user_id: {identity.providerUserId ?? "-"}</p>
                                    <p>open_id: {identity.openId ?? identity.externalSubjectId ?? "-"}</p>
                                  </div>
                                )}
                                {identity.provider !== "feishu" && (
                                  <p className="mt-1 font-mono">{identity.externalSubjectId ?? "-"}</p>
                                )}
                              </div>
                            ))}
                          </div>
                        ) : "-"}
                      </td>
                      <td className="px-4 py-3">
                        <div className="flex items-center gap-1.5">
                          <div className={`size-2 rounded-full ${frozen ? "bg-gray-400" : "bg-green-500"}`} />
                          <span className="text-xs">{frozen ? "已冻结" : t("statusActive")}</span>
                        </div>
                      </td>
                      <td className="px-4 py-3 text-xs text-muted-foreground">
                        <p>{user.profile?.mobile ?? "-"}</p>
                        <p>{user.profile?.email ?? "-"}</p>
                      </td>
                      <td className="px-4 py-3">
                        <div className="flex gap-1">
                          <Button variant="ghost" size="icon" className="size-7"><Edit className="size-3.5" /></Button>
                          <Button variant="ghost" size="icon" className="size-7"><Shield className="size-3.5" /></Button>
                          {frozen ? (
                            <Button
                              variant="ghost"
                              size="icon"
                              className="size-7 text-green-700"
                              disabled={actionUserId === user.userId}
                              onClick={() => void updateStatus(user, "unfreeze")}
                              title="解冻账号"
                            >
                              <Unlock className="size-3.5" />
                            </Button>
                          ) : (
                            <Button
                              variant="ghost"
                              size="icon"
                              className="size-7 text-destructive"
                              disabled={actionUserId === user.userId}
                              onClick={() => void updateStatus(user, "freeze")}
                              title="冻结账号"
                            >
                              <Snowflake className="size-3.5" />
                            </Button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
                {!loading && filteredUsers.length === 0 && (
                  <tr>
                    <td colSpan={8} className="px-4 py-8 text-center text-sm text-muted-foreground">暂无用户数据</td>
                  </tr>
                )}
                {loading && (
                  <tr>
                    <td colSpan={8} className="px-4 py-8 text-center text-sm text-muted-foreground">加载中...</td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
