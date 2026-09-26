"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "@/lib/navigation";
import {
  Bell,
  CheckCheck,
  Wallet,
  BookOpen,
  Megaphone,
  Headphones,
} from "lucide-react";
import { Card } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/* -- 通知类型 → 页面分类映射 -- */
type CategoryKey = "all" | "course" | "activity" | "service" | "finance";

const TYPE_CATEGORY: Record<string, CategoryKey> = {
  COURSE: "course",
  GRADE: "course",
  ANNOUNCEMENT: "activity",
  FINANCE: "finance",
  SYSTEM: "service",
};

const CATEGORIES: { key: CategoryKey; label: string; icon: typeof Bell }[] = [
  { key: "all", label: "全部", icon: Bell },
  { key: "course", label: "课程消息", icon: BookOpen },
  { key: "activity", label: "活动消息", icon: Megaphone },
  { key: "service", label: "服务消息", icon: Headphones },
  { key: "finance", label: "账户资金消息", icon: Wallet },
];

const CATEGORY_BADGE_STYLE: Record<CategoryKey, string> = {
  finance: "bg-emerald-500 text-white",
  course: "bg-blue-500 text-white",
  activity: "bg-purple-500 text-white",
  service: "bg-cyan-500 text-white",
  all: "",
};

const CATEGORY_LABELS: Record<CategoryKey, string> = {
  all: "全部",
  finance: "账户资金消息",
  course: "课程消息",
  activity: "活动消息",
  service: "服务消息",
};

interface NotificationItem {
  id: string;
  type: string;
  title: string;
  content?: string | null;
  unread: boolean;
  createdAt?: string | null;
}

function formatTime(value: string | null | undefined) {
  if (!value) return "";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  const now = Date.now();
  const diff = now - date.getTime();
  const minute = 60 * 1000;
  const hour = 60 * minute;
  const day = 24 * hour;
  if (diff < minute) return "刚刚";
  if (diff < hour) return `${Math.floor(diff / minute)} 分钟前`;
  if (diff < day) return `${Math.floor(diff / hour)} 小时前`;
  if (diff < 7 * day) return `${Math.floor(diff / day)} 天前`;
  return date.toLocaleDateString("zh-CN");
}

export function NotificationsContent() {
  const router = useRouter();
  const [activeCategory, setActiveCategory] = useState<CategoryKey>("all");
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch("/api/student/notifications?pageSize=100", {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "获取通知列表失败。");
      }
      setItems(Array.isArray(body.items) ? body.items : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : "获取通知列表失败。");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  async function markAllRead() {
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/student/notifications/read-all", {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "操作失败。");
      }
      setSuccess(`已将 ${body.marked ?? 0} 条消息标记为已读。`);
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "操作失败。");
    }
  }

  function openDetail(item: NotificationItem) {
    router.push(`/student/notifications/${item.id}`);
  }

  const unreadCount = items.filter((item) => item.unread).length;
  const filtered = items.filter((item) => {
    if (activeCategory === "all") return true;
    return (TYPE_CATEGORY[item.type] ?? "service") === activeCategory;
  });

  return (
    <div className="space-y-5">
      {/* 顶部工具栏 */}
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <Bell className="size-5 text-primary" />
          <p className="text-sm text-muted-foreground">
            共 {items.length} 条消息{unreadCount > 0 && <span className="ml-1 text-primary">，{unreadCount} 条未读</span>}
          </p>
        </div>
        <Button variant="ghost" size="sm" className="gap-1.5" onClick={() => void markAllRead()} disabled={unreadCount === 0}>
          <CheckCheck className="size-4" />
          全部已读
        </Button>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {/* 分类筛选 */}
      <div className="flex flex-wrap gap-2">
        {CATEGORIES.map((category) => {
          const Icon = category.icon;
          const active = activeCategory === category.key;
          return (
            <Button
              key={category.key}
              variant={active ? "default" : "outline"}
              size="sm"
              className="gap-1.5"
              onClick={() => setActiveCategory(category.key)}
            >
              <Icon className="size-3.5" />
              {category.label}
            </Button>
          );
        })}
      </div>

      {/* 消息列表 */}
      {loading ? (
        <Card className="py-12 text-center text-sm text-muted-foreground">加载中...</Card>
      ) : filtered.length === 0 ? (
        <Card className="py-12 text-center text-sm text-muted-foreground">
          暂无{categoriesOrder(activeCategory)}消息
        </Card>
      ) : (
        <Card className="divide-y">
          {filtered.map((item) => {
            const category = TYPE_CATEGORY[item.type] ?? "service";
            return (
              <button
                key={item.id}
                type="button"
                className={cn(
                  "flex w-full items-center gap-3 px-4 py-3 text-left transition-colors hover:bg-accent/50",
                  item.unread && "bg-primary/5"
                )}
                onClick={() => openDetail(item)}
              >
                {/* 未读圆点 */}
                <span
                  className={cn(
                    "size-2 shrink-0 rounded-full",
                    item.unread ? "bg-primary" : "bg-transparent"
                  )}
                />
                {/* 分类徽章 */}
                <Badge
                  className={cn(
                    "shrink-0 border-0 px-1.5 py-0 text-[10px] font-medium",
                    CATEGORY_BADGE_STYLE[category] ?? "bg-gray-500 text-white"
                  )}
                >
                  {CATEGORY_LABELS[category]}
                </Badge>
                {/* 标题与摘要 */}
                <div className="min-w-0 flex-1">
                  <p className={cn("truncate text-sm", item.unread ? "font-semibold" : "text-muted-foreground")}>
                    {item.title}
                  </p>
                  {item.content && (
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">{item.content}</p>
                  )}
                </div>
                <span className="shrink-0 text-xs text-muted-foreground">{formatTime(item.createdAt)}</span>
              </button>
            );
          })}
        </Card>
      )}
    </div>
  );
}

function categoriesOrder(category: CategoryKey) {
  if (category === "all") return "";
  return `该分类的`;
}