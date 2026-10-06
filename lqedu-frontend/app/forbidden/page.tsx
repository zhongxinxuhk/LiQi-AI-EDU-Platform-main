import Link from "next/link";
import { Button } from "@/components/ui/button";
import { BackButton } from "@/components/back-button";
import { Home, ShieldAlert } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";

export default function ForbiddenPage() {
  const t = getTranslations("Common.errorPages");
  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-background px-4">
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
          {t("forbiddenTitle")}
        </h2>

        {/* 描述 */}
        <p className="mb-8 text-muted-foreground">
          {t("forbiddenDesc")}
        </p>

        {/* 操作按钮 */}
        <div className="flex flex-col gap-3 sm:flex-row sm:justify-center">
          <Link href="/">
            <Button size="lg">
              <Home className="mr-2 h-4 w-4" />
              {t("backHome")}
            </Button>
          </Link>
          <BackButton />
        </div>
      </div>
    </div>
  );
}
