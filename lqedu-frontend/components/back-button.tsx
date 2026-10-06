"use client";

import { Button } from "@/components/ui/button";
import { ArrowLeft } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";

interface BackButtonProps {
  variant?: "default" | "outline" | "secondary" | "ghost" | "destructive" | "link";
  size?: "default" | "xs" | "sm" | "lg" | "icon" | "icon-xs" | "icon-sm" | "icon-lg";
  className?: string;
  children?: React.ReactNode;
}

export function BackButton({ variant = "outline", size = "lg", className, children }: BackButtonProps) {
  const t = getTranslations("Common.errorPages");
  return (
    <Button
      variant={variant}
      size={size}
      className={className}
      onClick={() => window.history.back()}
    >
      {children || (
        <>
          <ArrowLeft className="mr-2 h-4 w-4" />
          {t("backPrevious")}
        </>
      )}
    </Button>
  );
}
