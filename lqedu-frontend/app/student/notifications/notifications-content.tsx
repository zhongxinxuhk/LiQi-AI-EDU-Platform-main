"use client";

import { useState } from "react";
import { useRouter } from "@/lib/navigation";
import { beginNavigationFeedback } from "@/lib/navigation-feedback";
import {
  Bell,
  CheckCheck,
  Trash2,
  Check,
  CheckSquare,
  Wallet,
  BookOpen,
  Shield,
  AlertTriangle,
  Megaphone,
  Headphones,
  Square,
  MinusSquare,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { cn } from "@/lib/utils";

/* -- Message category filter -- */
type CategoryKey = "all" | "finance" | "course" | "security" | "exception" | "activity" | "service";

const CATEGORIES: { key: CategoryKey; label: string; icon: typeof Wallet }[] = [
  { key: "all", label: "全部", icon: Bell },
  { key: "finance", label: "账户资金消息", icon: Wallet },
  { key: "course", label: "课程消息", icon: BookOpen },
  { key: "security", label: "安全消息", icon: Shield },
  { key: "exception", label: "异常通知", icon: AlertTriangle },
  { key: "activity", label: "活动消息", icon: Megaphone },
  { key: "service", label: "服务消息", icon: Headphones },
];

const CATEGORY_BADGE_STYLE: Record<CategoryKey, string> = {
  finance: "bg-emerald-500 text-white",
  course: "bg-blue-500 text-white",
  security: "bg-rose-500 text-white",
  exception: "bg-amber-500 text-white",
  activity: "bg-purple-500 text-white",
  service: "bg-cyan-500 text-white",
  all: "",
};

/* -- Mock messages -- */
interface Message {
  id: string;
  category: CategoryKey;
  categoryLabel: string;
  title: string;
  time: string;
  unread: boolean;
}

const MESSAGES: Message[] = [
  { id: "1", category: "finance", categoryLabel: "账户资金消息", title: "GPU 资源计费扣款通知", time: "10分钟前", unread: true },
  { id: "2", category: "course", categoryLabel: "课程消息", title: "深度学习课程新增实验任务", time: "30分钟前", unread: true },
  { id: "3", category: "security", categoryLabel: "安全消息", title: "账号异地登录安全提醒", time: "1小时前", unread: true },
  { id: "4", category: "exception", categoryLabel: "异常通知", title: "实验环境 JupyterLab 连接超时", time: "2小时前", unread: true },
  { id: "5", category: "course", categoryLabel: "课程消息", title: "Python 机器学习作业截止提醒", time: "3小时前", unread: true },
  { id: "6", category: "activity", categoryLabel: "活动消息", title: "AI 算法竞赛报名开始", time: "5小时前", unread: true },
  { id: "7", category: "service", categoryLabel: "服务消息", title: "平台维护通知：本周六 22:00-02:00", time: "昨天", unread: false },
  { id: "8", category: "finance", categoryLabel: "账户资金消息", title: "本月资源使用账单已生成", time: "昨天", unread: false },
  { id: "9", category: "course", categoryLabel: "课程消息", title: "计算机视觉期中成绩已发布", time: "2天前", unread: false },
  { id: "10", category: "security", categoryLabel: "安全消息", title: "密码修改成功通知", time: "3天前", unread: false },
  { id: "11", category: "exception", categoryLabel: "异常通知", title: "GPU 显存不足任务自动终止", time: "3天前", unread: false },
  { id: "12", category: "service", categoryLabel: "服务消息", title: "实验环境续期申请已通过", time: "4天前", unread: false },
  { id: "13", category: "activity", categoryLabel: "活动消息", title: "大模型技术分享会邀请函", time: "5天前", unread: false },
  { id: "14", category: "course", categoryLabel: "课程消息", title: "自然语言处理课程更新", time: "5天前", unread: false },
  { id: "15", category: "finance", categoryLabel: "账户资金消息", title: "存储空间扩容费用确认", time: "6天前", unread: false },
];

export function NotificationsContent() {
  const router = useRouter();
  const [activeCategory, setActiveCategory] = useState<CategoryKey>("all");
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [messages, setMessages] = useState(MESSAGES);

  const filtered = activeCategory === "all"
    ? messages
    : messages.filter((m) => m.category === activeCategory);

  const unreadCount = messages.filter((m) => m.unread).length;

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

  const handleDelete = (ids: string[]) => {
    setMessages((prev) => prev.filter((m) => !ids.includes(m.id)));
    setSelected(new Set());
  };

  const handleMarkRead = (ids: string[]) => {
    setMessages((prev) => prev.map((m) => ids.includes(m.id) ? { ...m, unread: false } : m));
  };

  const handleMarkAllRead = () => {
    setMessages((prev) => prev.map((m) => ({ ...m, unread: false })));
  };

  const handleDeleteAll = () => {
    const ids = filtered.map((m) => m.id);
    setMessages((prev) => prev.filter((m) => !ids.includes(m.id)));
    setSelected(new Set());
  };

  const handleMessageClick = (id: string) => {
    beginNavigationFeedback("notification-detail");
    router.push(`/student/notifications/${id}`);
  };

  const allSelected = filtered.length > 0 && selected.size === filtered.length;
  const someSelected = selected.size > 0 && selected.size < filtered.length;

  return (
    <div className="space-y-4">
      {/* -- Category Tabs -- */}
      <div className="flex flex-wrap gap-1">
        {CATEGORIES.map((cat) => {
          const Icon = cat.icon;
          const isActive = activeCategory === cat.key;
          return (
            <button
              key={cat.key}
              onClick={() => { setActiveCategory(cat.key); setSelected(new Set()); }}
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
                <span className={cn(
                  "ml-0.5 text-[10px]",
                  isActive ? "text-primary-foreground/80" : "text-muted-foreground"
                )}>
                  ({unreadCount})
                </span>
              )}
            </button>
          );
        })}
      </div>

      {/* -- Bulk Actions Bar -- */}
      <Card>
        <CardContent className="flex items-center gap-3 border-b py-2.5">
          <button
            onClick={toggleSelectAll}
            className="flex items-center justify-center size-5 rounded border border-border"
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
            删除
          </Button>
          <Separator orientation="vertical" className="h-4" />
          <Button
            variant="ghost"
            size="sm"
            className="h-7 gap-1 text-xs"
            onClick={handleMarkAllRead}
          >
            <CheckCheck className="size-3.5" />
            全部已读
          </Button>
          <Button
            variant="ghost"
            size="sm"
            className="h-7 gap-1 text-xs text-destructive hover:text-destructive"
            onClick={handleDeleteAll}
          >
            <Trash2 className="size-3.5" />
            全部删除
          </Button>
        </CardContent>

        {/* -- Message List -- */}
        <CardContent className="p-0">
          {filtered.length === 0 ? (
            <div className="flex flex-col items-center justify-center py-16 text-muted-foreground">
              <Bell className="mb-3 size-10 opacity-40" />
              <p className="text-sm">暂无消息</p>
            </div>
          ) : (
            <div className="divide-y divide-border">
              {filtered.map((msg) => (
                <MessageRow
                  key={msg.id}
                  msg={msg}
                  checked={selected.has(msg.id)}
                  onToggle={() => toggleSelect(msg.id)}
                  onDelete={() => handleDelete([msg.id])}
                  onMarkRead={() => handleMarkRead([msg.id])}
                  onClick={() => handleMessageClick(msg.id)}
                />
              ))}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}

/* -- Single Message Row -- */
function MessageRow({
  msg, checked, onToggle, onDelete, onMarkRead, onClick,
}: {
  msg: Message;
  checked: boolean;
  onToggle: () => void;
  onDelete: () => void;
  onMarkRead: () => void;
  onClick: () => void;
}) {
  return (
    <div
      onClick={onClick}
      className={cn(
        "group flex cursor-pointer items-start gap-3 px-4 py-3.5 transition-all hover:bg-accent/40 hover:shadow-[inset_0_0_0_1px] hover:shadow-border/50",
        msg.unread && "bg-primary/[0.02]"
      )}
    >
      {/* Checkbox */}
      <button
        onClick={(e) => { e.stopPropagation(); onToggle(); }}
        className="mt-0.5 flex size-4.5 shrink-0 items-center justify-center rounded border border-border"
      >
        {checked && <Check className="size-3 text-primary" />}
      </button>

      {/* Unread dot */}
      <div className="mt-1.5 shrink-0">
        <div
          className={cn(
            "size-2 rounded-full",
            msg.unread ? "bg-red-500" : "bg-transparent"
          )}
        />
      </div>

      {/* Content */}
      <div className="flex-1 min-w-0">
        <div className="flex items-center gap-2">
          <Badge
            className={cn(
              "shrink-0 text-[10px] font-medium border-0 px-1.5 py-0",
              CATEGORY_BADGE_STYLE[msg.category]
            )}
          >
            {msg.categoryLabel}
          </Badge>
        </div>
        <p
          className={cn(
            "mt-1 text-sm leading-relaxed",
            msg.unread ? "font-medium text-foreground" : "text-muted-foreground"
          )}
        >
          {msg.title}
        </p>
      </div>

      {/* Time (default) / Actions (hover) */}
      <div className="shrink-0 text-right">
        {/* Time - visible by default, hidden on hover */}
        <span className="text-xs text-muted-foreground group-hover:hidden">
          {msg.time}
        </span>
        {/* Actions - hidden by default, visible on hover */}
        <div className="hidden items-center gap-1 group-hover:flex">
          {msg.unread && (
            <>
              <button
                onClick={(e) => { e.stopPropagation(); onMarkRead(); }}
                className="rounded px-1.5 py-0.5 text-xs text-primary transition-colors hover:bg-primary/10"
              >
                标记已读
              </button>
              <span className="text-xs text-muted-foreground">|</span>
            </>
          )}
          <button
            onClick={(e) => { e.stopPropagation(); onDelete(); }}
            className="rounded px-1.5 py-0.5 text-xs text-destructive transition-colors hover:bg-destructive/10"
          >
            删除
          </button>
        </div>
      </div>
    </div>
  );
}
