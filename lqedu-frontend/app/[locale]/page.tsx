import { setRequestLocale } from "next-intl/server";
import { useTranslations } from "next-intl";
import Link from "next/link";
import { Button } from "@/components/ui/button";
import { ThemeToggle } from "@/components/theme-toggle";
import { LocaleSwitcher } from "@/components/locale-switcher";
import {
  GraduationCap,
  BookOpen,
  FlaskConical,
  Brain,
  ShieldCheck,
  ArrowRight,
} from "lucide-react";

type Props = {
  params: Promise<{ locale: string }>;
};

export default async function HomePage({ params }: Props) {
  const { locale } = await params;
  setRequestLocale(locale);

  return <HomeContent />;
}

const FEATURES = [
  { icon: BookOpen, titleKey: "featureTeach" as const, descKey: "featureTeachDesc" as const },
  { icon: FlaskConical, titleKey: "featureLab" as const, descKey: "featureLabDesc" as const },
  { icon: Brain, titleKey: "featureAI" as const, descKey: "featureAIDesc" as const },
  { icon: ShieldCheck, titleKey: "featureSecurity" as const, descKey: "featureSecurityDesc" as const },
];

function HomeContent() {
  const t = useTranslations("Home");
  const tCommon = useTranslations("Common");

  return (
    <div className="flex min-h-dvh flex-col bg-background">
      <header className="flex h-14 items-center justify-between border-b px-6">
        <div className="flex items-center gap-2">
          <GraduationCap className="size-6 text-primary" />
          <span className="text-lg font-semibold">{tCommon("appName")}</span>
        </div>
        <div className="flex items-center gap-2">
          <LocaleSwitcher />
          <ThemeToggle />
          <Link href="/login">
            <Button size="sm">{t("loginBtn")}</Button>
          </Link>
        </div>
      </header>

      <main className="flex flex-1 flex-col items-center justify-center px-6 py-20">
        <div className="mx-auto max-w-3xl text-center">
          <h1 className="text-4xl font-bold tracking-tight sm:text-5xl">
            {t("title")}
          </h1>
          <p className="mt-4 text-lg text-muted-foreground">
            {t("description")}
          </p>
          <div className="mt-8 flex flex-wrap items-center justify-center gap-3">
            <Link href="/login">
              <Button size="lg" className="gap-2">
                {t("loginBtn")} <ArrowRight className="size-4" />
              </Button>
            </Link>
            <Link href="/login/teacher">
              <Button size="lg" variant="outline">
                {t("teacherLoginBtn")}
              </Button>
            </Link>
          </div>
        </div>

        <div className="mx-auto mt-16 grid max-w-5xl gap-6 sm:grid-cols-2 lg:grid-cols-4">
          {FEATURES.map((feat) => {
            const Icon = feat.icon;
            return (
              <div
                key={feat.titleKey}
                className="flex flex-col items-center gap-3 rounded-xl border bg-card p-6 text-center shadow-sm transition-shadow hover:shadow-md"
              >
                <div className="flex size-12 items-center justify-center rounded-xl bg-primary/10">
                  <Icon className="size-6 text-primary" />
                </div>
                <h3 className="text-sm font-semibold">{t(feat.titleKey)}</h3>
                <p className="text-xs text-muted-foreground">{t(feat.descKey)}</p>
              </div>
            );
          })}
        </div>
      </main>

      <footer className="border-t py-6 text-center text-xs text-muted-foreground">
        © 2026 LiQi AI — {tCommon("appName")}
      </footer>
    </div>
  );
}
