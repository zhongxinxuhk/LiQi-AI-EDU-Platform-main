"use client";

import { createPortal } from "react-dom";
import { LoaderCircle, LogOut } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";

export function LogoutOverlay({ show }: { show: boolean }) {
  const t = getTranslations("Common.errorPages");
  if (!show || typeof document === "undefined") {
    return null;
  }

  return createPortal(
    <div className="fixed inset-0 z-[1000] grid place-items-center bg-background/80 backdrop-blur-md animate-in fade-in duration-200">
      <div className="flex min-w-72 flex-col items-center rounded-xl border bg-card px-8 py-7 text-center shadow-2xl animate-in zoom-in-95 slide-in-from-bottom-2 duration-300">
        <span className="relative mb-5 flex size-14 items-center justify-center rounded-full bg-destructive/10 text-destructive">
          <LogOut className="size-6" />
          <LoaderCircle className="absolute -right-1 -top-1 size-5 animate-spin text-primary" />
        </span>
        <p className="text-base font-semibold text-foreground">{t("loggingOutTitle")}</p>
        <p className="mt-2 text-sm text-muted-foreground">{t("loggingOutDesc")}</p>
        <div className="mt-5 h-1 w-48 overflow-hidden rounded-full bg-muted">
          <div className="logout-progress-track h-full w-1/2 rounded-full bg-primary" />
        </div>
      </div>
    </div>,
    document.body
  );
}
