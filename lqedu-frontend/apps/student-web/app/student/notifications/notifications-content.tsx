"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import {
  Bell,
  CheckCheck,
  Trash2,
  Check,
  CheckSquare,
  BookOpen,
  Shield,
  AlertTriangle,
  Headphones,
  Square,
  MinusSquare,
  RefreshCw,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { cn } from "@/lib/utils";
import type { StudentNotificationItem } from "@/app/api/student/notifications/route";

type CategoryKey = "all" | "course" | "security" | "exception" | "service";

const CATEGORIES: { key: CategoryKey; label: string; icon: typeof Bell }[] = [
  { key: "all", label: "全部", icon: Bell },
  { key: "course", label: "课程与评测", icon: BookOpen },
  { key: "security", label: "账号与安全", icon: Shield },
  { key: "exception", label: "环境异常", icon: AlertTriangle },
  { key: "service", label: "平台通知", icon: Headphones },
];

const CATEGORY_BADGE_STYLE: Record<CategoryKey, string> = {
  course: "bg-blue-500 text-white",
  security: "bg-rose-500 text-white",
  exception: "bg-amber-500 text-white",
  service: "bg-cyan-500 text-white",
  all: "",
};

interface NotificationsApiPayload {
  updatedAt: string;
  userId: string;
  sources: { lab: boolean; audit: boolean };
  items: StudentNotificationItem[];
}

interface LocalNotificationState {
  readIds: string[];
  deletedIds: string[];
}

const INBOX_PREF_KEY = "notifications_inbox_state";

async function loadInboxStateFromBackend(): Promise<LocalNotificationState> {
  try {
    const res = await fetch("/api/ops/preferences/me", { cache: "no-store" });
    if (!res.ok) return { readIds: [], deletedIds: [] };
    const map = (await res.json()) as Record<string, string>;
    const raw = map?.[INBOX_PREF_KEY];
    if (!raw) return { readIds: [], deletedIds: [] };
    const parsed = JSON.parse(raw) as Partial<LocalNotificationState>;
    return {
      readIds: Array.isArray(parsed.readIds) ? parsed.readIds : [],
      deletedIds: Array.isArray(parsed.deletedIds) ? parsed.deletedIds : [],
    };
  } catch {
    return { readIds: [], deletedIds: [] };
  }
}

function saveInboxStateToBackend(state: LocalNotificationState) {
  void fetch(`/api/ops/preferences/me/${encodeURIComponent(INBOX_PREF_KEY)}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ value: JSON.stringify(state) }),
  }).catch(() => {});
}

function formatTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("zh-CN", {
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function NotificationsContent() {
  const router = useRouter();
  const [activeCategory, setActiveCategory] = useState<CategoryKey>("all");
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [payload, setPayload] = useState<NotificationsApiPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [readIds, setReadIds] = useState<Set<string>>(new Set());
  const [deletedIds, setDeletedIds] = useState<Set<string>>(new Set());

  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const res = await fetch("/api/student/notifications", { cache: "no-store" });
        if (!res.ok) {
          const err = (await res.json().catch(() => ({}))) as { message?: string };
          if (active) setError(err.message || `加载消息失败 (${res.status})`);
          return;
        }
        const data = (await res.json()) as NotificationsApiPayload;
        const remote = await loadInboxStateFromBackend();
        if (!active) return;
        setPayload(data);
        setError(null);
        setReadIds(new Set(remote.readIds));
        setDeletedIds(new Set(remote.deletedIds));
      } catch (e) {
        if (active) setError(e instanceof Error ? e.message : "加载通知列表失败");
      } finally {
        if (active) setLoading(false);
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshTick]);

  const handleRefresh = () => {
    setLoading(true);
    setError(null);
    setRefreshTick((t) => t + 1);
  };

  const userId = payload?.userId ?? "";
  const persistState = useCallback(
    (nextRead: Set<string>, nextDeleted: Set<string>) => {
      if (!userId) return;
      saveInboxStateToBackend({
        readIds: [...nextRead],
        deletedIds: [...nextDeleted],
      });
    },
    [userId]
  );

  const visibleItems = useMemo(() => {
    const items = payload?.items ?? [];
    return items.filter((item) => !deletedIds.has(item.id));
  }, [payload?.items, deletedIds]);

  const filtered = useMemo(() => {
    if (activeCategory === "all") return visibleItems;
    return visibleItems.filter((item) => item.category === activeCategory);
  }, [visibleItems, activeCategory]);

  const unreadCount = useMemo(
    () => visibleItems.filter((item) => !readIds.has(item.id)).length,
    [visibleItems, readIds]
  );

  const toggleSelect = (id: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const toggleSelectAll = () => {
    if (selected.size === filtered.length) {
      setSelected(new Set());
    } else {
      setSelected(new Set(filtered.map((m) => m.id)));
    }
  };

  const handleMarkRead = (ids: string[]) => {
    const nextRead = new Set(readIds);
    for (const id of ids) {
      nextRead.add(id);
      if (id.startsWith("ops-ann-")) {
        const annId = id.slice("ops-ann-".length);
        void fetch(`/api/ops/public/announcements/${encodeURIComponent(annId)}/read`, {
          method: "POST",
        }).catch(() => {});
      }
    }
    setReadIds(nextRead);
    persistState(nextRead, deletedIds);
  };

  const handleMarkAllRead = () => {
    const nextRead = new Set(readIds);
    for (const item of visibleItems) nextRead.add(item.id);
    setReadIds(nextRead);
    persistState(nextRead, deletedIds);
  };

  const handleDelete = (ids: string[]) => {
    const nextDeleted = new Set(deletedIds);
    for (const id of ids) nextDeleted.add(id);
    setDeletedIds(nextDeleted);
    setSelected(new Set());
    persistState(readIds, nextDeleted);
  };

  const handleDeleteAll = () => {
    handleDelete(filtered.map((m) => m.id));
  };

  const handleMessageClick = (id: string) => {
    handleMarkRead([id]);
    beginNavigationFeedback("notification-detail");
    router.push(`/student/notifications/${encodeURIComponent(id)}`);
  };

  const allSelected = filtered.length > 0 && selected.size === filtered.length;
  const someSelected = selected.size > 0 && selected.size < filtered.length;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-1">
          {CATEGORIES.map((cat) => {
            const Icon = cat.icon;
            const isActive = activeCategory === cat.key;
            return (
              <button
                key={cat.key}
                onClick={() => {
                  setActiveCategory(cat.key);
                  setSelected(new Set());
                }}
                className={cn(
                  "flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-sm transition-colors",
                  isActive
                    ? "bg-primary text-primary-foreground"
                    : "text-muted-foreground hover:bg-accent hover:text-foreground"
                )}
              >
                <Icon className="size-3.5" />
                {cat.label}
                {cat.key === "all" && unreadCount > 0 && (
                  <span
                    className={cn(
                      "ml-0.5 text-[10px]",
                      isActive ? "text-primary-foreground/80" : "text-muted-foreground"
                    )}
                  >
                    ({unreadCount})
                  </span>
                )}
              </button>
            );
          })}
        </div>

        <Button variant="outline" size="sm" className="gap-1.5" onClick={handleRefresh} disabled={loading}>
          <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
          刷新动态
        </Button>
      </div>

      {error && (
        <div className="rounded-lg border border-destructive/40 bg-destructive/5 px-4 py-3 text-sm text-destructive">
          {error}
        </div>
      )}

      <Card>
        <CardContent className="flex flex-wrap items-center gap-3 border-b py-2.5">
          <button
            onClick={toggleSelectAll}
            className="flex size-5 items-center justify-center rounded border border-border"
          >
            {allSelected ? (
              <CheckSquare className="size-4 text-primary" />
            ) : someSelected ? (
              <MinusSquare className="size-4 text-primary" />
            ) : (
              <Square className="size-3.5 text-muted-foreground" />
            )}
          </button>
          <span className="text-xs text-muted-foreground">
            {selected.size > 0 ? `已选 ${selected.size} 条` : "全选"}
          </span>
          <Separator orientation="vertical" className="h-4" />
          <Button
            variant="ghost"
            size="sm"
            className="h-7 gap-1 text-xs"
            disabled={selected.size === 0}
            onClick={() => handleMarkRead([...selected])}
          >
            <Check className="size-3.5" />
            标记已读
          </Button>
          <Button
            variant="ghost"
            size="sm"
            className="h-7 gap-1 text-xs"
            disabled={selected.size === 0}
            onClick={() => handleDelete([...selected])}
          >
            <Trash2 className="size-3.5" />
            隐藏
          </Button>
          <Separator orientation="vertical" className="h-4" />
          <Button
            variant="ghost"
            size="sm"
            className="h-7 gap-1 text-xs"
            disabled={unreadCount === 0}
            onClick={handleMarkAllRead}
          >
            <CheckCheck className="size-3.5" />
            全部已读
          </Button>
          <Button
            variant="ghost"
            size="sm"
            className="h-7 gap-1 text-xs text-destructive hover:text-destructive"
            disabled={filtered.length === 0}
            onClick={handleDeleteAll}
          >
            <Trash2 className="size-3.5" />
            清空当前分类
          </Button>
        </CardContent>

        <CardContent className="p-0">
          {loading ? (
            <div className="flex flex-col items-center justify-center py-16 text-muted-foreground">
              <RefreshCw className="mb-3 size-6 animate-spin opacity-60" />
              <p className="text-sm">正在同步实训评测与账号安全动态...</p>
            </div>
          ) : filtered.length === 0 ? (
            <div className="flex flex-col items-center justify-center py-16 text-muted-foreground">
              <Bell className="mb-3 size-10 opacity-40" />
              <p className="text-sm">当前暂无通知消息</p>
            </div>
          ) : (
            <div className="divide-y divide-border">
              {filtered.map((msg) => {
                const unread = !readIds.has(msg.id);
                return (
                  <div
                    key={msg.id}
                    onClick={() => handleMessageClick(msg.id)}
                    className={cn(
                      "group flex cursor-pointer items-start gap-3 px-4 py-3.5 transition-all hover:bg-accent/40",
                      unread && "bg-primary/[0.02]"
                    )}
                  >
                    <button
                      onClick={(e) => {
                        e.stopPropagation();
                        toggleSelect(msg.id);
                      }}
                      className="mt-0.5 flex size-4.5 shrink-0 items-center justify-center rounded border border-border"
                    >
                      {selected.has(msg.id) && <Check className="size-3 text-primary" />}
                    </button>

                    <div className="mt-1.5 shrink-0">
                      <div
                        className={cn("size-2 rounded-full", unread ? "bg-red-500" : "bg-transparent")}
                      />
                    </div>

                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-2">
                        <Badge
                          className={cn(
                            "shrink-0 border-0 px-1.5 py-0 text-[10px] font-medium",
                            CATEGORY_BADGE_STYLE[msg.category]
                          )}
                        >
                          {msg.categoryLabel}
                        </Badge>
                        <span className="truncate text-xs text-muted-foreground">{msg.sender}</span>
                      </div>
                      <p
                        className={cn(
                          "mt-1 text-sm leading-relaxed",
                          unread ? "font-medium text-foreground" : "text-muted-foreground"
                        )}
                      >
                        {msg.title}
                      </p>
                      <p className="mt-0.5 truncate text-xs text-muted-foreground">{msg.summary}</p>
                    </div>

                    <div className="shrink-0 text-right">
                      <span className="text-xs text-muted-foreground group-hover:hidden">
                        {formatTime(msg.createdAt)}
                      </span>
                      <div className="hidden items-center gap-1 group-hover:flex">
                        {unread && (
                          <>
                            <button
                              onClick={(e) => {
                                e.stopPropagation();
                                handleMarkRead([msg.id]);
                              }}
                              className="rounded px-1.5 py-0.5 text-xs text-primary transition-colors hover:bg-primary/10"
                            >
                              标记已读
                            </button>
                            <span className="text-xs text-muted-foreground">|</span>
                          </>
                        )}
                        <button
                          onClick={(e) => {
                            e.stopPropagation();
                            handleDelete([msg.id]);
                          }}
                          className="rounded px-1.5 py-0.5 text-xs text-destructive transition-colors hover:bg-destructive/10"
                        >
                          隐藏
                        </button>
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
