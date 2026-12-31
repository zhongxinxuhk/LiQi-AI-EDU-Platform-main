import { redirect } from "next/navigation";
import { User, Mail, Phone, Building, GraduationCap } from "lucide-react";
import Link from "next/link";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { cn } from "@/lib/utils";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";
import type { AuthenticatedIdentity } from "@/lib/auth/identity";
import { getActiveIdentityOption, getDisplayName, getInitial } from "@/lib/auth/user-display";
import { ProfileLearningPanels } from "@/components/student/profile-learning-panels";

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

function ProfileContent({ identity }: { identity: AuthenticatedIdentity | null }) {
  const displayName = getDisplayName(identity);
  const initial = getInitial(identity);
  const activeIdentity = getActiveIdentityOption(identity);

  return (
    <div className="space-y-6">
      <div className="grid gap-6 lg:grid-cols-3">
        <Card>
          <CardContent className="flex flex-col items-center pt-6 text-center">
            <Avatar size="lg" className={cn("size-24")}>
              <AvatarImage src={identity?.profile?.avatarUrl ?? ""} alt={displayName} />
              <AvatarFallback className="bg-primary/10 text-2xl font-semibold text-primary">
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

            <Link href="/student/settings" className="mt-4 block w-full">
              <Button variant="outline" className="w-full">
                编辑与安全设置
              </Button>
            </Link>
          </CardContent>
        </Card>

        <ProfileLearningPanels />
      </div>
    </div>
  );
}
