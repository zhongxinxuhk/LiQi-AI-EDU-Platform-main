"use client";

import { Button } from "@/components/ui/button";
import { ArrowLeft } from "lucide-react";

interface BackButtonProps {
  variant?: "default" | "outline" | "secondary" | "ghost" | "destructive" | "link";
  size?: "default" | "xs" | "sm" | "lg" | "icon" | "icon-xs" | "icon-sm" | "icon-lg";
  className?: string;
  children?: React.ReactNode;
}

export function BackButton({ variant = "outline", size = "lg", className, children }: BackButtonProps) {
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
          返回上一页
        </>
      )}
    </Button>
  );
}
