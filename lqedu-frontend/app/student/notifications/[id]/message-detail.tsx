"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams } from "next/navigation";
import Link from "next/link";
import {
  ArrowLeft,
  Clock,
  Tag,
  User,
} from "lucide-react";
import { getTranslations } from "@/lib/static-translations";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import { notificationDestination } from "@/lib/student-notifications";

const TYPE_BADGE_STYLE: Record<string, string> = {
  FINANCE: "bg-emerald-500 text-white",
  COURSE: "bg-blue-500 text-white",
  GRADE: "bg-blue-500 text-white",
  ANNOUNCEMENT: "bg-purple-500 text-white",
  SYSTEM: "bg-cyan-500 text-white",
};

/** 类型 → zh.json 键；未知类型回退到 detail.fallbackType（不能直接拼键，否则会显示原始键名）。 */
const TYPE_LABEL_KEYS: Record<string, string> = {
  FINANCE: "typeLabels.FINANCE",
  COURSE: "typeLabels.COURSE",
  GRADE: "typeLabels.GRADE",
  ANNOUNCEMENT: "typeLabels.ANNOUNCEMENT",
  SYSTEM: "typeLabels.SYSTEM",
};

interface NotificationDetail {
  id: string;
  type: string;
  senderId?: string | null;
  title: string;
  content?: string | null;
  link?: string | null;
  unread: boolean;
  createdAt?: string | null;
}

function formatTime(value: string | null | undefined) {
  if (!value) return "-";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("zh-CN", { hour12: false });
}

export function MessageDetailContent() {
  const t = getTranslations("Student.notifications");
  const params = useParams();
  const id = (params?.id as string) ?? "";
  const [detail, setDetail] = useState<NotificationDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const markRead = useCallback(async () => {
    try {
      await fetch(`/api/student/notifications/${id}/read`, {
        method: "POST",
        credentials: "include",
      });
    } catch {
      /* 标记失败不阻塞阅读 */
    }
  }, [id]);

  useEffect(() => {
    let cancelled = false;
    const timer = window.setTimeout(async () => {
      setLoading(true);
      setDetail(null);
      setError("");
      try {
        const response = await fetch(`/api/student/notifications/${id}`, {
          cache: "no-store",
          credentials: "include",
        });
        const body = await response.json();
        if (!response.ok) {
          throw new Error(body.message ?? t("detail.loadFailed"));
        }
        if (!cancelled) {
          setDetail(body);
          if (body.unread) {
            void markRead();
          }
        }
      } catch (err) {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : t("detail.loadFailed"));
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }, 0);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [id, markRead, t]);

  const destination = detail && detail.id === id
    ? notificationDestination(detail.type, detail.senderId, detail.link)
    : null;
  return (
    <div className="space-y-6">
      <Link href="/student/notifications">
        <Button variant="ghost" size="sm" className="gap-1.5 text-muted-foreground hover:text-foreground">
          <ArrowLeft className="size-4" />
          {t("detail.back")}
        </Button>
      </Link>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

      {loading ? (
        <Card>
          <CardContent className="py-12 text-center text-sm text-muted-foreground">{t("detail.loading")}</CardContent>
        </Card>
      ) : detail ? (
        <Card>
          <CardContent className="p-6">
            <div className="space-y-3">
              <h1 className="text-xl font-bold leading-tight">{detail.title}</h1>
              <div className="flex flex-wrap items-center gap-4 text-sm text-muted-foreground">
                <span className="flex items-center gap-1.5">
                  <Clock className="size-3.5" />
                  {formatTime(detail.createdAt)}
                </span>
                <span className="flex items-center gap-1.5">
                  <Tag className="size-3.5" />
                  <Badge
                    className={cn(
                      "border-0 px-1.5 py-0 text-[10px] font-medium",
                      TYPE_BADGE_STYLE[detail.type] ?? "bg-gray-500 text-white"
                    )}
                  >
                    {TYPE_LABEL_KEYS[detail.type] ? t(TYPE_LABEL_KEYS[detail.type]) : t("detail.fallbackType")}
                  </Badge>
                </span>
                <span className="flex items-center gap-1.5">
                  <User className="size-3.5" />
                  {t("detail.sender")}
                </span>
              </div>
            </div>

            <Separator className="my-5" />

            <div className="whitespace-pre-wrap text-sm leading-relaxed">
              {detail.content || t("detail.noContent")}
            </div>

            {destination?.examResult ? (
              <Link href={destination.href} className="mt-4 inline-block text-sm text-primary underline-offset-4 hover:underline focus-visible:underline">
                {t("detail.viewExamResult")}
              </Link>
            ) : destination && (
              <a
                href={destination.href}
                target="_blank"
                rel="noreferrer"
                className="mt-4 inline-block text-sm text-primary hover:underline"
              >
                {t("detail.viewLink")}
              </a>
            )}
          </CardContent>
        </Card>
      ) : null}
    </div>
  );
}
