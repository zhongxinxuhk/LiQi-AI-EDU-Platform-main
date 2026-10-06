"use client";

import Link from "next/link";
import { Home, ShieldAlert } from "lucide-react";
import { useClientMounted } from "@/lib/use-client-mounted";
import { getTranslations } from "@/lib/static-translations";

export default function Forbidden() {
  const t = getTranslations("Common.errorPages");
  const mounted = useClientMounted();

  return (
    <div className="landing-noise flex min-h-screen flex-col items-center justify-center bg-background px-4">
      <div
        className={`mx-auto max-w-lg text-center transition-all duration-700 ${mounted ? "opacity-100 translate-y-0" : "opacity-0 translate-y-8"}`}
      >
        <h1 className="font-heading text-[12rem] leading-none tracking-tighter text-destructive/10 sm:text-[16rem]">
          403
        </h1>

        <div className="-mt-8">
          <div className="mb-6 flex justify-center">
            <div className="inline-flex h-16 w-16 items-center justify-center rounded-2xl bg-destructive/10">
              <ShieldAlert className="size-8 text-destructive" />
            </div>
          </div>
          <h2 className="font-heading text-3xl tracking-tight sm:text-4xl">
            {t("forbiddenTitle")}
          </h2>
          <p className="mx-auto mt-3 max-w-sm text-sm text-muted-foreground leading-relaxed">
            {t("forbiddenDescShort")}
          </p>
        </div>

        <div className="mt-10 flex flex-col items-center gap-3 sm:flex-row sm:justify-center">
          <Link href="/">
            <div className="inline-flex h-10 items-center gap-2 rounded-lg bg-primary px-5 text-sm font-semibold text-primary-foreground shadow-lg shadow-primary/20 transition-all hover:shadow-xl hover:shadow-primary/25 active:scale-[0.97]">
              <Home className="size-4" />
              {t("backHome")}
            </div>
          </Link>
        </div>
      </div>

      <div className="pointer-events-none absolute inset-0 overflow-hidden">
        <div className="absolute -right-32 top-1/4 h-80 w-80 rounded-full bg-destructive/4 blur-3xl" />
      </div>
    </div>
  );
}
