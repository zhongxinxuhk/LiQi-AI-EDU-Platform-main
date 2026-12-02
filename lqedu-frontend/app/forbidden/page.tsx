import Link from "next/link";
import { Button } from "@/components/ui/button";
import { BackButton } from "@/components/back-button";
import { Home, ShieldAlert } from "lucide-react";

export default function ForbiddenPage() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-background px-4 pb-20">
      <div className="mx-auto max-w-md text-center">
        {/* 图标 */}
        <div className="mb-6 flex justify-center">
          <div className="rounded-full bg-destructive/10 p-6">
            <ShieldAlert className="h-16 w-16 text-destructive" />
          </div>
        </div>

        {/* 403 大数字 */}
        <h1 className="mb-4 text-8xl font-bold leading-none text-muted-foreground/20">
          403
        </h1>

        {/* 标题 */}
        <h2 className="mb-2 text-2xl font-semibold tracking-tight">
          访问被拒绝
        </h2>

        {/* 描述 */}
        <p className="mb-8 text-muted-foreground">
          抱歉，您没有权限访问此页面。如果您认为这是一个错误，请联系管理员获取相应权限。
        </p>

        {/* 操作按钮 */}
        <div className="flex flex-col gap-3 sm:flex-row sm:justify-center">
          <Link href="/">
            <Button size="lg">
              <Home className="mr-2 h-4 w-4" />
              返回首页
            </Button>
          </Link>
          <BackButton />
        </div>
      </div>
    </div>
  );
}
