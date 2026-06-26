import Link from "next/link";
import { Button } from "@/components/ui/button";
import { BackButton } from "@/components/back-button";
import { Home } from "lucide-react";

export default function NotFound() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-background px-4">
      <div className="mx-auto max-w-md text-center">
        {/* 404 大数字 */}
        <h1 className="mb-4 text-[10rem] font-bold leading-none text-muted-foreground/20">
          404
        </h1>

        {/* 标题 */}
        <h2 className="mb-2 text-2xl font-semibold tracking-tight">
          页面未找到
        </h2>

        {/* 描述 */}
        <p className="mb-8 text-muted-foreground">
          抱歉，您访问的页面不存在或已被移除。请检查 URL 是否正确，或返回首页继续浏览。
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
