"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import {
  Building2,
  KeyRound,
  GraduationCap,
  ShieldCheck,
  ArrowRight,
  RefreshCw,
  CheckCircle2,
  AlertCircle,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

interface OrgMembership {
  userId: string;
  organizationId: string | null;
  orgCode: string | null;
  orgName: string | null;
  role: string;
  status: string;
  memberNo: string | null;
  tokenVersion: number;
  platformAdmin: boolean;
}

type ModeTab = "create_org" | "org_invite" | "class_join";

const ROLE_LABELS: Record<string, { label: string; dashboardHref: string }> = {
  ORG_OWNER: { label: "机构域主", dashboardHref: "/admin/dashboard" },
  ORG_ADMIN: { label: "机构管理员", dashboardHref: "/admin/dashboard" },
  TEACHER: { label: "授课教师", dashboardHref: "/teacher/dashboard" },
  STUDENT: { label: "在校学生", dashboardHref: "/student/dashboard" },
  UNASSIGNED: { label: "未入域待定账号", dashboardHref: "/onboarding" },
};

export function OrgOnboardingContent({ displayName }: { displayName: string }) {
  const [membership, setMembership] = useState<OrgMembership | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshTick, setRefreshTick] = useState(0);
  const [tab, setTab] = useState<ModeTab>("create_org");

  // Create org form
  const [orgCode, setOrgCode] = useState("");
  const [orgName, setOrgName] = useState("");
  const [orgShortName, setOrgShortName] = useState("");
  const [uscc, setUscc] = useState("");
  const [primaryDomain, setPrimaryDomain] = useState("");
  const [ownerMemberNo, setOwnerMemberNo] = useState("");

  // Accept org invite form
  const [inviteCode, setInviteCode] = useState("");
  const [inviteMemberNo, setInviteMemberNo] = useState("");

  // Class join form
  const [joinCode, setJoinCode] = useState("");
  const [joinMessage, setJoinMessage] = useState("");

  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState<{ type: "ok" | "err"; text: string } | null>(null);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/iam/me/membership", { cache: "no-store" });
        if (res.ok && active) {
          setMembership((await res.json()) as OrgMembership);
        }
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const roleMeta = ROLE_LABELS[membership?.role || "UNASSIGNED"] ?? ROLE_LABELS.UNASSIGNED;
  const isAssigned = Boolean(membership?.organizationId && membership?.role !== "UNASSIGNED");

  const handleCreateOrg = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setFeedback(null);
    try {
      const res = await fetch("/api/iam/organizations/create", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          code: orgCode.trim(),
          name: orgName.trim(),
          shortName: orgShortName.trim() || undefined,
          unifiedSocialCreditCode: uscc.trim() || undefined,
          primaryDomain: primaryDomain.trim() || undefined,
          memberNo: ownerMemberNo.trim() || undefined,
        }),
      });
      const body = (await res.json().catch(() => ({}))) as { message?: string; orgName?: string; role?: string };
      if (!res.ok) {
        setFeedback({ type: "err", text: body.message || `创建机构域失败 (${res.status})` });
        return;
      }
      setFeedback({
        type: "ok",
        text: `机构域「${body.orgName || orgName}」创建成功！您已自动成为机构域主（${body.role || "ORG_OWNER"}），请重新登录或进入管理工作台。`,
      });
      setRefreshTick((v) => v + 1);
    } catch (err) {
      setFeedback({ type: "err", text: err instanceof Error ? err.message : "创建机构域失败" });
    } finally {
      setSubmitting(false);
    }
  };

  const handleAcceptInvite = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setFeedback(null);
    try {
      const res = await fetch(`/api/iam/invitations/${encodeURIComponent(inviteCode.trim())}/accept`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ memberNo: inviteMemberNo.trim() || undefined }),
      });
      const body = (await res.json().catch(() => ({}))) as { message?: string; orgName?: string; role?: string };
      if (!res.ok) {
        setFeedback({ type: "err", text: body.message || `接受邀请失败 (${res.status})` });
        return;
      }
      setFeedback({
        type: "ok",
        text: `已成功加入「${body.orgName || "机构域"}」，您的唯一业务角色已确立为：${body.role || "成员"}。`,
      });
      setInviteCode("");
      setRefreshTick((v) => v + 1);
    } catch (err) {
      setFeedback({ type: "err", text: err instanceof Error ? err.message : "接受邀请失败" });
    } finally {
      setSubmitting(false);
    }
  };

  const handleClassJoin = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setFeedback(null);
    try {
      const res = await fetch("/api/student/classes/join", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          joinCode: joinCode.trim(),
          requestMessage: joinMessage.trim() || undefined,
        }),
      });
      const body = (await res.json().catch(() => ({}))) as { message?: string; status?: string };
      if (!res.ok) {
        setFeedback({ type: "err", text: body.message || `加入班级失败 (${res.status})` });
        return;
      }
      setFeedback({
        type: "ok",
        text: `入班请求已处理（状态：${body.status || "已提交"}）。若为免审班级，您已自动定型为本域在校学生（STUDENT）。`,
      });
      setJoinCode("");
      setRefreshTick((v) => v + 1);
    } catch (err) {
      setFeedback({ type: "err", text: err instanceof Error ? err.message : "加入班级失败" });
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="mx-auto max-w-4xl space-y-6 px-4 py-10">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">机构域与身份引导中心</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            你好，{displayName}。FORGE AI LAB 采用严格的「单账号单一角色互斥」机制，请完成机构域归属与唯一角色定型。
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => {
              setLoading(true);
              setRefreshTick((v) => v + 1);
            }}
            disabled={loading}
          >
            <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          </Button>
          <Link href="/">
            <Button variant="ghost" size="sm">
              返回门户首页
            </Button>
          </Link>
        </div>
      </div>

      {/* 当前机构域状态卡 */}
      <Card>
        <CardContent className="flex flex-wrap items-center justify-between gap-4 p-5">
          <div className="flex items-center gap-3">
            <div className="flex size-11 items-center justify-center rounded-xl bg-primary/10">
              <ShieldCheck className="size-6 text-primary" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <p className="text-sm font-semibold">
                  {loading
                    ? "正在查询机构域归属..."
                    : isAssigned
                      ? `${membership?.orgName} (${membership?.orgCode})`
                      : "当前尚未加入任何机构域"}
                </p>
                <Badge variant={isAssigned ? "default" : "secondary"}>{roleMeta.label}</Badge>
              </div>
              <p className="mt-0.5 text-xs text-muted-foreground">
                单角色互斥铁律：学生账号不可转为教师或管理员（毕业返聘请使用教工号重新注册新账号）；教职工不可降格为学生。
              </p>
            </div>
          </div>

          {isAssigned && (
            <Link href={roleMeta.dashboardHref}>
              <Button size="sm" className="gap-1.5">
                进入工作台 <ArrowRight className="size-3.5" />
              </Button>
            </Link>
          )}
        </CardContent>
      </Card>

      {feedback && (
        <div
          className={cn(
            "flex items-start gap-2 rounded-lg border px-4 py-3 text-sm",
            feedback.type === "ok"
              ? "border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300"
              : "border-destructive/40 bg-destructive/5 text-destructive"
          )}
        >
          {feedback.type === "ok" ? (
            <CheckCircle2 className="mt-0.5 size-4 shrink-0" />
          ) : (
            <AlertCircle className="mt-0.5 size-4 shrink-0" />
          )}
          <span>{feedback.text}</span>
        </div>
      )}

      {/* 三条入域路径切换 */}
      <div className="grid gap-3 sm:grid-cols-3">
        {[
          { key: "create_org" as const, icon: Building2, title: "创建机构域", desc: "开通高校/学院专属域，成为唯一域主" },
          { key: "org_invite" as const, icon: KeyRound, title: "机构邀请码入域", desc: "凭域主/管理员签发的邀请码加入" },
          { key: "class_join" as const, icon: GraduationCap, title: "班级邀请码入班", desc: "输入教师班级码，定型为在读学生" },
        ].map((item) => {
          const Icon = item.icon;
          const active = tab === item.key;
          return (
            <button
              key={item.key}
              onClick={() => {
                setTab(item.key);
                setFeedback(null);
              }}
              className={cn(
                "flex flex-col items-start rounded-xl border p-4 text-left transition-all",
                active
                  ? "border-primary bg-primary/5 ring-1 ring-primary"
                  : "hover:bg-accent"
              )}
            >
              <Icon className={cn("size-5", active ? "text-primary" : "text-muted-foreground")} />
              <p className="mt-2.5 text-sm font-semibold">{item.title}</p>
              <p className="mt-0.5 text-xs text-muted-foreground">{item.desc}</p>
            </button>
          );
        })}
      </div>

      {/* 表单面板 */}
      {tab === "create_org" && (
        <Card>
          <CardHeader>
            <CardTitle className="text-base">创建高校 / 机构域账户（自动成为 ORG_OWNER）</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleCreateOrg(e)} className="space-y-4">
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="space-y-1.5">
                  <label className="text-xs font-medium">机构编码（唯一，如 HNSEC-EDU）*</label>
                  <Input value={orgCode} onChange={(e) => setOrgCode(e.target.value)} placeholder="HNSEC-EDU" required />
                </div>
                <div className="space-y-1.5">
                  <label className="text-xs font-medium">机构全称 *</label>
                  <Input value={orgName} onChange={(e) => setOrgName(e.target.value)} placeholder="湖南网络安全学院" required />
                </div>
                <div className="space-y-1.5">
                  <label className="text-xs font-medium">机构简称</label>
                  <Input value={orgShortName} onChange={(e) => setOrgShortName(e.target.value)} placeholder="湖网安" />
                </div>
                <div className="space-y-1.5">
                  <label className="text-xs font-medium">统一社会信用代码</label>
                  <Input value={uscc} onChange={(e) => setUscc(e.target.value)} placeholder="18 位统一社会信用代码（可选）" />
                </div>
                <div className="space-y-1.5">
                  <label className="text-xs font-medium">机构主域名（用于自动路由专属 IdP）</label>
                  <Input value={primaryDomain} onChange={(e) => setPrimaryDomain(e.target.value)} placeholder="campus.edu.cn" />
                </div>
                <div className="space-y-1.5">
                  <label className="text-xs font-medium">域主工号</label>
                  <Input value={ownerMemberNo} onChange={(e) => setOwnerMemberNo(e.target.value)} placeholder="T0001" />
                </div>
              </div>
              <Button type="submit" disabled={submitting || isAssigned}>
                {submitting ? "创建中..." : isAssigned ? "当前账号已归属机构域" : "立即创建机构域并成为域主"}
              </Button>
            </form>
          </CardContent>
        </Card>
      )}

      {tab === "org_invite" && (
        <Card>
          <CardHeader>
            <CardTitle className="text-base">使用机构域邀请码（管理员 / 教师 / 学生定向入域）</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleAcceptInvite(e)} className="grid gap-4 sm:grid-cols-3">
              <Input
                value={inviteCode}
                onChange={(e) => setInviteCode(e.target.value)}
                placeholder="输入邀请码（如 TCH-XXXXXXXX）"
                required
              />
              <Input
                value={inviteMemberNo}
                onChange={(e) => setInviteMemberNo(e.target.value)}
                placeholder="教工号或学号（可选）"
              />
              <Button type="submit" disabled={submitting}>
                {submitting ? "验证中..." : "验证并接受邀请"}
              </Button>
            </form>
          </CardContent>
        </Card>
      )}

      {tab === "class_join" && (
        <Card>
          <CardHeader>
            <CardTitle className="text-base">使用教学班级邀请码加入班级（定型为在校学生）</CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleClassJoin(e)} className="grid gap-4 sm:grid-cols-3">
              <Input
                value={joinCode}
                onChange={(e) => setJoinCode(e.target.value)}
                placeholder="输入教师提供的班级编号/邀请码"
                required
              />
              <Input
                value={joinMessage}
                onChange={(e) => setJoinMessage(e.target.value)}
                placeholder="入班说明（如姓名/学号）"
              />
              <Button type="submit" disabled={submitting}>
                {submitting ? "提交中..." : "申请加入班级"}
              </Button>
            </form>
          </CardContent>
        </Card>
      )}
    </div>
  );
}
