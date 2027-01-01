"use client";

import { useEffect, useState } from "react";
import { useParams } from "next/navigation";
import Link from "next/link";
import { ArrowLeft, Clock, Tag, User, ExternalLink, RefreshCw } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import type { StudentNotificationItem } from "@/app/api/student/notifications/route";

const CATEGORY_BADGE_STYLE: Record<string, string> = {
  course: "bg-blue-500 text-white",
  security: "bg-rose-500 text-white",
  exception: "bg-amber-500 text-white",
  service: "bg-cyan-500 text-white",
};

function formatDateTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("zh-CN");
}

export function MessageDetailContent() {
  const params = useParams();
  const rawId = (params?.id as string) ?? "";
  const id = decodeURIComponent(rawId);

  const [item, setItem] = useState<StudentNotificationItem | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    (async () => {
      setLoading(true);
      setError(null);
      try {
        const res = await fetch("/api/student/notifications", { cache: "no-store" });
        if (!res.ok) throw new Error(`获取消息详情失败 (${res.status})`);
        const data = (await res.json()) as { items?: StudentNotificationItem[] };
        const found = (data.items ?? []).find((entry) => entry.id === id) ?? null;
        if (active) setItem(found);
        if (found && found.id.startsWith("ops-ann-")) {
          const annId = found.id.slice("ops-ann-".length);
          void fetch(`/api/ops/public/announcements/${encodeURIComponent(annId)}/read`, {
            method: "POST",
          }).catch(() => {});
        }
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载失败");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [id]);

  return (
    <div className="space-y-6">
      <Link href="/student/notifications">
        <Button variant="ghost" size="sm" className="gap-1.5 text-muted-foreground hover:text-foreground">
          <ArrowLeft className="size-4" />
          返回消息列表
        </Button>
      </Link>

      <Card>
        <CardContent className="p-6">
          {loading ? (
            <div className="flex items-center justify-center py-12 text-sm text-muted-foreground">
              <RefreshCw className="mr-2 size-4 animate-spin" />
              正在加载通知详情...
            </div>
          ) : error ? (
            <p className="py-8 text-center text-sm text-destructive">{error}</p>
          ) : !item ? (
            <div className="space-y-2 py-8 text-center">
              <p className="text-sm font-medium">未找到该通知记录</p>
              <p className="text-xs text-muted-foreground">通知编号：{id || "-"}</p>
            </div>
          ) : (
            <>
              <div className="space-y-3">
                <h1 className="text-xl font-bold leading-tight">{item.title}</h1>
                <div className="flex flex-wrap items-center gap-4 text-sm text-muted-foreground">
                  <span className="flex items-center gap-1.5">
                    <Clock className="size-3.5" />
                    {formatDateTime(item.createdAt)}
                  </span>
                  <span className="flex items-center gap-1.5">
                    <Tag className="size-3.5" />
                    <Badge
                      className={cn(
                        "border-0 px-1.5 py-0 text-[10px] font-medium",
                        CATEGORY_BADGE_STYLE[item.category] ?? "bg-gray-500 text-white"
                      )}
                    >
                      {item.categoryLabel}
                    </Badge>
                  </span>
                  <span className="flex items-center gap-1.5">
                    <User className="size-3.5" />
                    {item.sender}
                  </span>
                </div>
              </div>

              <Separator className="my-5" />

              <div className="space-y-5 text-sm leading-relaxed text-foreground">
                <p>{item.summary}</p>

                {item.details.length > 0 && (
                  <div className="overflow-x-auto rounded-lg border">
                    <table className="w-full border-collapse text-sm">
                      <tbody>
                        {item.details.map((row) => (
                          <tr key={row.label} className="border-b last:border-b-0">
                            <td className="w-36 bg-muted/40 px-4 py-2.5 font-medium text-muted-foreground">
                              {row.label}
                            </td>
                            <td className="px-4 py-2.5">{row.value}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}

                {item.actionHref && (
                  <div className="pt-2">
                    <Link href={item.actionHref}>
                      <Button size="sm" className="gap-1.5">
                        {item.actionLabel || "前往处理"}
                        <ExternalLink className="size-3.5" />
                      </Button>
                    </Link>
                  </div>
                )}
              </div>
            </>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
