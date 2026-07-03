import { Suspense } from "react";
import { UniversityLogin } from "@/components/auth/university-login";

export default function LoginPage() {
  return (
    <Suspense fallback={null}>
      <UniversityLogin
        title="账号密码"
        subtitle="统一身份认证"
        accountPlaceholder="请输入学号/工号/管理员账号"
      />
    </Suspense>
  );
}
