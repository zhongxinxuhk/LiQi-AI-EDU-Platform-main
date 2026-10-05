import { AccountProfileSettings } from "@/components/account/account-profile-settings";
import { AuditLogViewer } from "@/components/account/audit-log-viewer";
import { getCurrentIdentity, redirectToLoginAfterUserRemoved, UserNotFoundError } from "@/lib/auth/current-user";

export default async function TeacherSettingsPage() {
  let identity;
  try {
    identity = await getCurrentIdentity();
  } catch (error) {
    if (error instanceof UserNotFoundError) {
      // 不能在此直接 deleteSession()（RSC 渲染期写 cookie 会 500），见该函数注释
      redirectToLoginAfterUserRemoved();
    }
    throw error;
  }
  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">教师账号设置</h1>
        <p className="text-sm text-muted-foreground">维护账号资料、学工号、学校院系和第三方身份展示信息。</p>
      </div>
      <AccountProfileSettings identity={identity} />
      <AuditLogViewer
        endpoint="/api/auth/audit/logs"
        title="我的审计日志"
        description="仅显示当前教师账号自己的登录与操作记录。"
      />
    </div>
  );
}
