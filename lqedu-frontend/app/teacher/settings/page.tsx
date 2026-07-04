import { AccountProfileSettings } from "@/components/account/account-profile-settings";
import { getCurrentIdentity } from "@/lib/auth/current-user";

export default async function TeacherSettingsPage() {
  const identity = await getCurrentIdentity();
  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">教师账号设置</h1>
        <p className="text-sm text-muted-foreground">维护账号资料、学工号、学校院系和第三方身份展示信息。</p>
      </div>
      <AccountProfileSettings identity={identity} />
    </div>
  );
}
