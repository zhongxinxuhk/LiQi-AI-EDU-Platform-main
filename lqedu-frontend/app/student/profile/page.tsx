import { redirect } from "next/navigation";
import {
  User,
  Mail,
  Phone,
  Building,
  GraduationCap,
  Award,
  BookOpen,
  TrendingUp,
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { cn } from "@/lib/utils";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { getActiveIdentityOption, getDisplayName, getInitial } from "@/lib/auth/user-display";


export default async function Page() {
  let identity;
  try {
    identity = await getCurrentIdentity();
  } catch (error) {
    if (error instanceof UserNotFoundError) {
      await deleteSession();
      redirect("/login");
    }
    throw error;
  }
  return <ProfileContent identity={identity} />;
}

/* ── 成绩数据 ── */
const GRADES = [
  { course: "深度学习原理与实践", score: 92 },
  { course: "Python 机器学习", score: 85 },
  { course: "大语言模型应用开发", score: 88 },
  { course: "计算机视觉基础", score: 95 },
  { course: "自然语言处理", score: 78 },
];

/* ── 学习轨迹数据 ── */
const ACTIVITIES = [
  { text: "完成深度学习第8章作业", time: "2小时前" },
  { text: "参加Python编程测验", time: "昨天" },
  { text: "提交大模型微调实验报告", time: "2天前" },
  { text: "完成计算机视觉期中考试", time: "3天前" },
  { text: "加入AI Agent实训项目", time: "5天前" },
];

/* ── 分数等级颜色 ── */
function scoreColor(score: number) {
  if (score >= 90) return "text-emerald-600 dark:text-emerald-400";
  if (score >= 80) return "text-blue-600 dark:text-blue-400";
  if (score >= 70) return "text-amber-600 dark:text-amber-400";
  return "text-red-600 dark:text-red-400";
}

function scoreBadgeVariant(score: number): "default" | "secondary" | "outline" {
  if (score >= 90) return "default";
  if (score >= 80) return "secondary";
  return "outline";
}

function ProfileContent({ identity }: { identity: AuthenticatedIdentity | null }) {
  const displayName = getDisplayName(identity);
  const initial = getInitial(identity);
  const activeIdentity = getActiveIdentityOption(identity);

  return (
    <div className="space-y-6">
      <div className="grid gap-6 lg:grid-cols-3">
        {/* ════════════ 左列：个人资料卡 ════════════ */}
        <Card>
          <CardContent className="flex flex-col items-center pt-6 text-center">
            <Avatar size="lg" className={cn("size-24")}>
              <AvatarImage src={identity?.profile?.avatarUrl ?? ""} alt={displayName} />
              <AvatarFallback className="text-2xl font-semibold bg-primary/10 text-primary">
                {initial}
              </AvatarFallback>
            </Avatar>

            <h2 className="mt-4 text-xl font-semibold tracking-tight">{displayName}</h2>

            <div className="mt-4 w-full space-y-3 text-left">
              <Separator />
              <div className="flex items-center gap-3 py-1">
                <User className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">学工号</p>
                  <p className="text-sm font-medium">{activeIdentity?.identityNumber || "未设置"}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 py-1">
                <GraduationCap className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">学校</p>
                  <p className="text-sm font-medium">{activeIdentity?.schoolName || "未设置"}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 py-1">
                <Building className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">院系</p>
                  <p className="text-sm font-medium">{activeIdentity?.collegeName || activeIdentity?.majorName || "未设置"}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 py-1">
                <Mail className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">邮箱</p>
                  <p className="text-sm font-medium">{identity?.profile?.email || "未设置"}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 py-1">
                <Phone className="size-4 shrink-0 text-muted-foreground" />
                <div className="flex-1">
                  <p className="text-xs text-muted-foreground">手机</p>
                  <p className="text-sm font-medium">{identity?.profile?.mobile || "未设置"}</p>
                </div>
              </div>
              <Separator />
            </div>

            <Button variant="outline" className="mt-4 w-full">
              编辑信息
            </Button>
          </CardContent>
        </Card>

        {/* ════════════ 中列：学业统计 ════════════ */}
        <div className="space-y-6">
          {/* 成绩概览 */}
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2 text-base">
                <Award className="size-4 text-primary" />
                我的成绩
              </CardTitle>
            </CardHeader>
            <CardContent>
              <div className="grid grid-cols-3 gap-4">
                <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                  <TrendingUp className="size-5 text-emerald-500 mb-1" />
                  <span className="text-2xl font-bold text-foreground">3.72</span>
                  <span className="text-xs text-muted-foreground">GPA</span>
                </div>
                <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                  <BookOpen className="size-5 text-blue-500 mb-1" />
                  <span className="text-2xl font-bold text-foreground">
                    96<span className="text-sm font-normal text-muted-foreground">/160</span>
                  </span>
                  <span className="text-xs text-muted-foreground">总学分</span>
                </div>
                <div className="flex flex-col items-center rounded-lg bg-muted/50 p-3">
                  <GraduationCap className="size-5 text-purple-500 mb-1" />
                  <span className="text-2xl font-bold text-foreground">
                    12<span className="text-sm font-normal text-muted-foreground">门</span>
                  </span>
                  <span className="text-xs text-muted-foreground">已修课程</span>
                </div>
              </div>
            </CardContent>
          </Card>

          {/* 课程成绩列表 */}
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2 text-base">
                <BookOpen className="size-4 text-primary" />
                课程成绩
              </CardTitle>
            </CardHeader>
            <CardContent>
              <div className="space-y-3">
                {GRADES.map((item) => (
                  <div
                    key={item.course}
                    className="flex items-center justify-between rounded-lg p-2.5 transition-colors hover:bg-accent"
                  >
                    <span className="text-sm font-medium">{item.course}</span>
                    <Badge variant={scoreBadgeVariant(item.score)} className={cn("text-sm font-semibold", scoreColor(item.score))}>
                      {item.score}
                    </Badge>
                  </div>
                ))}
              </div>
            </CardContent>
          </Card>
        </div>

        {/* ════════════ 右列：学习轨迹 ════════════ */}
        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2 text-base">
              <TrendingUp className="size-4 text-primary" />
              学习轨迹
            </CardTitle>
          </CardHeader>
          <CardContent>
            <div className="relative space-y-0">
              {/* 时间线连接线 */}
              <div className="absolute left-[11px] top-2 bottom-2 w-px bg-border" />

              {ACTIVITIES.map((activity, i) => (
                <div key={i} className="relative flex items-start gap-4 pb-6 last:pb-0">
                  {/* 时间线圆点 */}
                  <div
                    className={cn(
                      "relative z-10 mt-1 size-[22px] shrink-0 rounded-full border-2",
                      i === 0
                        ? "border-primary bg-primary/20"
                        : "border-border bg-background"
                    )}
                  >
                    <div
                      className={cn(
                        "absolute inset-1 rounded-full",
                        i === 0 ? "bg-primary" : "bg-muted-foreground/30"
                      )}
                    />
                  </div>

                  {/* 内容 */}
                  <div className="flex-1 pt-0.5">
                    <p className={cn("text-sm", i === 0 ? "font-medium" : "text-foreground/80")}>
                      {activity.text}
                    </p>
                    <p className="mt-0.5 text-xs text-muted-foreground">
                      {activity.time}
                    </p>
                  </div>
                </div>
              ))}
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
