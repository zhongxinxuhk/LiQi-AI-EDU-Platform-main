"use client";

import { useEffect, useState } from "react";
import {
  Check,
  RefreshCw,
  Shield,
  KeyRound,
  Copy,
  ShieldAlert,
  CheckCircle2,
  XCircle,
  Building2,
} from "lucide-react";
import { Link } from "@/lib/navigation";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface RoleSummaryDto {
  role: string;
  name: string;
  description: string;
  totalUsers: number;
  activeUsers: number;
  frozenUsers: number;
  permissions: string[];
}

interface SecurityPolicyDto {
  maxLoginAttempts: number;
  lockoutMinutes: number;
  minPasswordLength: number;
  requireStrongPassword: boolean;
  sessionTimeoutMinutes: number;
}

interface MembershipDto {
  organizationId: string | null;
  orgCode: string | null;
  orgName: string | null;
  role: string;
}

interface TransitionRow {
  id: string;
  userId: string;
  fromRole: string;
  toRole: string;
  reason: string | null;
  status: string;
  createdAt: string;
}

const FALLBACK_ROLES: RoleSummaryDto[] = [
  {
    role: "admin",
    name: "平台 / 机构管理员",
    description: "拥有本机构域用户治理、教务统筹、算力调度、审计合规与全局系统配置权限（不叠加教师角色）。",
    totalUsers: 0,
    activeUsers: 0,
    frozenUsers: 0,
    permissions: ["iam:user:manage", "iam:idp:config", "academic:manage", "compute:manage", "audit:read"],
  },
  {
    role: "teacher",
    name: "授课教师",
    description: "负责教学班级管理、课程与实验模板发布、课堂巡检与学生作品批改。",
    totalUsers: 0,
    activeUsers: 0,
    frozenUsers: 0,
    permissions: ["academic:class:teach", "lab:template:manage", "lab:grade:write", "classroom:monitor"],
  },
  {
    role: "student",
    name: "在校学生",
    description: "可加入教学班级、启动实训容器工作空间、提交实验报告与查看个人成绩（毕业返聘须用工号重注）。",
    totalUsers: 0,
    activeUsers: 0,
    frozenUsers: 0,
    permissions: ["academic:class:join", "lab:workspace:run", "lab:submission:write", "profile:self"],
  },
];

export function AdminRolesBoard() {
  const [roles, setRoles] = useState<RoleSummaryDto[]>(FALLBACK_ROLES);
  const [membership, setMembership] = useState<MembershipDto | null>(null);
  const [transitions, setTransitions] = useState<TransitionRow[]>([]);
  const [policy, setPolicy] = useState<SecurityPolicyDto>({
    maxLoginAttempts: 5,
    lockoutMinutes: 15,
    minPasswordLength: 8,
    requireStrongPassword: false,
    sessionTimeoutMinutes: 120,
  });

  const [inviteType, setInviteType] = useState<"TEACHER" | "STUDENT" | "ORG_ADMIN">("TEACHER");
  const [inviteMaxUses, setInviteMaxUses] = useState("10");
  const [generatedCode, setGeneratedCode] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [savingPolicy, setSavingPolicy] = useState(false);
  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const [rolesRes, policyRes, memRes] = await Promise.all([
          fetch("/api/admin/iam/roles", { cache: "no-store" }),
          fetch("/api/admin/iam/security-policy", { cache: "no-store" }),
          fetch("/api/iam/me/membership", { cache: "no-store" }),
        ]);

        if (rolesRes.ok && active) {
          const data = (await rolesRes.json()) as RoleSummaryDto[];
          if (Array.isArray(data) && data.length > 0) setRoles(data);
        }
        if (policyRes.ok && active) {
          setPolicy((await policyRes.json()) as SecurityPolicyDto);
        }
        if (memRes.ok && active) {
          const mem = (await memRes.json()) as MembershipDto;
          setMembership(mem);
          if (mem.organizationId) {
            const trRes = await fetch(
              `/api/iam/organizations/${encodeURIComponent(mem.organizationId)}/role-transitions`,
              { cache: "no-store" }
            );
            if (trRes.ok && active) {
              const list = (await trRes.json()) as TransitionRow[];
              setTransitions(Array.isArray(list) ? list : []);
            }
          }
        }
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const handleSavePolicy = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingPolicy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch("/api/admin/iam/security-policy", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(policy),
      });
      const body = (await res.json().catch(() => ({}))) as Partial<SecurityPolicyDto> & { message?: string };
      if (!res.ok) {
        setError(body.message || `更新安全策略失败 (${res.status})`);
        return;
      }
      setNotice("IAM 登录防爆破与密码安全基线已持久化更新。");
    } finally {
      setSavingPolicy(false);
    }
  };

  const handleGenerateInvite = async () => {
    if (!membership?.organizationId) {
      setError("当前管理员尚未绑定机构域，请先前往「机构域引导中心」创建机构域。");
      return;
    }
    setError(null);
    setNotice(null);
    const res = await fetch(`/api/iam/organizations/${encodeURIComponent(membership.organizationId)}/invitations`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        inviteType,
        maxUses: Number(inviteMaxUses) || 1,
        expireHours: 168,
      }),
    });
    const body = (await res.json().catch(() => ({}))) as { inviteCode?: string; message?: string };
    if (!res.ok) {
      setError(body.message || `签发邀请码失败 (${res.status})`);
      return;
    }
    setGeneratedCode(body.inviteCode || null);
    setNotice(`已签发 ${inviteType} 邀请码：${body.inviteCode}`);
  };

  const handleReviewTransition = async (requestId: string, action: "approve" | "reject") => {
    setError(null);
    setNotice(null);
    const res = await fetch(`/api/iam/role-transitions/${encodeURIComponent(requestId)}/${action}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ comment: action === "approve" ? "管理员审批通过" : "管理员驳回" }),
    });
    const body = (await res.json().catch(() => ({}))) as { message?: string };
    if (!res.ok) {
      setError(body.message || `审批操作失败 (${res.status})`);
      return;
    }
    setNotice(action === "approve" ? "已批准角色原子切换并递增目标令牌版本。" : "已驳回该角色变更申请。");
    setRefreshTick((v) => v + 1);
  };

  const totalAssigned = roles.reduce((sum, r) => sum + r.totalUsers, 0);

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">机构域角色互斥、提权审批与安全策略</h1>
          <p className="text-sm text-muted-foreground">
            严格执行「单用户单角色互斥」（当前在库角色授权 {totalAssigned} 人）；学生返聘须用教工号重注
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
            className="gap-1.5"
          >
            <RefreshCw className={`size-3.5 ${loading ? "animate-spin" : ""}`} />
            刷新
          </Button>
          <Link href="/onboarding">
            <Button variant="outline" size="sm" className="gap-1.5">
              <Building2 className="size-3.5" />
              机构域引导页
            </Button>
          </Link>
          <Link href="/admin/users">
            <Button size="sm">管理账号列表</Button>
          </Link>
        </div>
      </div>

      {notice && (
        <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-2.5 text-sm text-emerald-700 dark:text-emerald-300">
          {notice}
        </div>
      )}
      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/5 px-4 py-2.5 text-sm text-destructive">
          {error}
        </div>
      )}

      {/* 三角色实时分布卡 */}
      <div className="grid gap-4 sm:grid-cols-3">
        {roles.map((role) => (
          <Card key={role.role}>
            <CardContent className="p-5">
              <div className="flex items-start justify-between">
                <div className="flex items-center gap-3">
                  <div className="flex size-10 items-center justify-center rounded-xl bg-purple-100 dark:bg-purple-950">
                    <Shield className="size-5 text-purple-600" />
                  </div>
                  <div>
                    <h3 className="text-sm font-semibold">{role.name}</h3>
                    <p className="font-mono text-[11px] uppercase text-muted-foreground">{role.role}</p>
                  </div>
                </div>
                <Badge variant="secondary" className="text-xs">
                  {loading ? "…" : `${role.totalUsers} 人`}
                </Badge>
              </div>
              <p className="mt-3 text-xs text-muted-foreground">{role.description}</p>
              <div className="mt-2 flex items-center gap-3 text-[11px] text-muted-foreground">
                <span>正常：{role.activeUsers}</span>
                <span>冻结：{role.frozenUsers}</span>
              </div>
              <div className="mt-3 flex flex-wrap gap-1.5">
                {role.permissions.map((p) => (
                  <span key={p} className="inline-flex items-center gap-1 rounded-md bg-muted px-2 py-0.5 font-mono text-[11px]">
                    <Check className="size-3 text-green-500" /> {p}
                  </span>
                ))}
              </div>
            </CardContent>
          </Card>
        ))}
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        {/* 机构域邀请码签发 */}
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <KeyRound className="size-4 text-primary" />
              机构域角色邀请码签发
              {membership?.orgName && (
                <Badge variant="outline" className="ml-auto text-[11px]">
                  {membership.orgName}
                </Badge>
              )}
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-4">
            <div className="flex flex-wrap gap-2">
              {(["TEACHER", "STUDENT", "ORG_ADMIN"] as const).map((t) => (
                <Button
                  key={t}
                  type="button"
                  size="sm"
                  variant={inviteType === t ? "default" : "outline"}
                  onClick={() => setInviteType(t)}
                >
                  {t === "TEACHER" ? "教师邀请码" : t === "STUDENT" ? "学生邀请码" : "域管理员邀请码"}
                </Button>
              ))}
            </div>
            <div className="flex items-center gap-2">
              <Input
                type="number"
                min={1}
                max={500}
                value={inviteMaxUses}
                onChange={(e) => setInviteMaxUses(e.target.value)}
                className="w-28"
                placeholder="可用次数"
              />
              <Button size="sm" onClick={() => void handleGenerateInvite()}>
                生成邀请码
              </Button>
            </div>
            {generatedCode && (
              <div className="flex items-center justify-between rounded-lg border bg-muted/30 px-3 py-2 font-mono text-sm">
                <span>{generatedCode}</span>
                <Button
                  variant="ghost"
                  size="sm"
                  className="h-7 gap-1 text-xs"
                  onClick={() => void navigator.clipboard?.writeText(generatedCode)}
                >
                  <Copy className="size-3.5" /> 复制
                </Button>
              </div>
            )}
          </CardContent>
        </Card>

        {/* IAM 防爆破与安全基线策略 */}
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="flex items-center gap-2 text-base">
              <ShieldAlert className="size-4 text-primary" />
              IAM 登录防爆破与密码基线
            </CardTitle>
          </CardHeader>
          <CardContent>
            <form onSubmit={(e) => void handleSavePolicy(e)} className="space-y-3">
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs text-muted-foreground">最大连续失败次数 (3-20)</label>
                  <Input
                    type="number"
                    min={3}
                    max={20}
                    value={policy.maxLoginAttempts}
                    onChange={(e) => setPolicy((p) => ({ ...p, maxLoginAttempts: Number(e.target.value) }))}
                  />
                </div>
                <div>
                  <label className="text-xs text-muted-foreground">触发锁定时长 (分钟)</label>
                  <Input
                    type="number"
                    min={1}
                    max={1440}
                    value={policy.lockoutMinutes}
                    onChange={(e) => setPolicy((p) => ({ ...p, lockoutMinutes: Number(e.target.value) }))}
                  />
                </div>
                <div>
                  <label className="text-xs text-muted-foreground">最小密码长度 (6-32)</label>
                  <Input
                    type="number"
                    min={6}
                    max={32}
                    value={policy.minPasswordLength}
                    onChange={(e) => setPolicy((p) => ({ ...p, minPasswordLength: Number(e.target.value) }))}
                  />
                </div>
                <div>
                  <label className="text-xs text-muted-foreground">会话超时 (分钟)</label>
                  <Input
                    type="number"
                    min={15}
                    max={10080}
                    value={policy.sessionTimeoutMinutes}
                    onChange={(e) => setPolicy((p) => ({ ...p, sessionTimeoutMinutes: Number(e.target.value) }))}
                  />
                </div>
              </div>
              <Button size="sm" type="submit" disabled={savingPolicy}>
                {savingPolicy ? "保存中..." : "保存安全基线"}
              </Button>
            </form>
          </CardContent>
        </Card>
      </div>

      {/* 角色提权审批单列表 */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="text-base">
            角色提权 / 变更审批队列 ({transitions.filter((t) => t.status === "PENDING").length} 待审批)
          </CardTitle>
        </CardHeader>
        <CardContent>
          {transitions.length === 0 ? (
            <p className="py-6 text-center text-xs text-muted-foreground">
              当前机构域暂无角色提权或变更审批记录
            </p>
          ) : (
            <div className="space-y-2.5">
              {transitions.map((tr) => (
                <div key={tr.id} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border px-4 py-3">
                  <div>
                    <div className="flex items-center gap-2 text-sm font-medium">
                      <span className="font-mono text-xs">{tr.userId.slice(0, 8)}</span>
                      <Badge variant="outline">{tr.fromRole}</Badge>
                      <span>→</span>
                      <Badge variant="default">{tr.toRole}</Badge>
                      <Badge variant="secondary">{tr.status}</Badge>
                    </div>
                    {tr.reason && <p className="mt-1 text-xs text-muted-foreground">说明：{tr.reason}</p>}
                  </div>
                  {tr.status === "PENDING" && (
                    <div className="flex items-center gap-2">
                      <Button
                        size="sm"
                        className="h-7 gap-1 text-xs"
                        onClick={() => void handleReviewTransition(tr.id, "approve")}
                      >
                        <CheckCircle2 className="size-3.5" /> 批准切换
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        className="h-7 gap-1 text-xs text-destructive"
                        onClick={() => void handleReviewTransition(tr.id, "reject")}
                      >
                        <XCircle className="size-3.5" /> 驳回
                      </Button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
