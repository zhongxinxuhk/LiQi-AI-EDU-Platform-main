"use client";

import { useCallback, useEffect, useState } from "react";
import { Megaphone, Pin, RefreshCw, Send } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface AnnouncementRow {
  id: string;
  title: string;
  content: string;
  category: string;
  priority: string;
  target_scope: string;
  target_value?: string;
  status: string;
  pinned: boolean;
  read_count?: number;
  created_by?: string;
  publish_at?: string;
}

export default function AdminAnnouncementsPage() {
  const [rows, setRows] = useState<AnnouncementRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [title, setTitle] = useState("");
  const [content, setContent] = useState("");
  const [category, setCategory] = useState("SYSTEM");
  const [priority, setPriority] = useState("NORMAL");
  const [pinned, setPinned] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch("/api/ops/announcements", { cache: "no-store" });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "获取公告列表失败");
      setRows(Array.isArray(data) ? (data as AnnouncementRow[]) : []);
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const t = setTimeout(() => {
      void load();
    }, 0);
    return () => clearTimeout(t);
  }, [load]);

  const handleCreate = async (publishNow: boolean) => {
    if (!title.trim() || !content.trim()) {
      setError("请填写公告标题和正文内容");
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      const res = await fetch("/api/ops/announcements", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          title: title.trim(),
          content: content.trim(),
          category,
          priority,
          targetScope: "ALL",
          pinned,
          publishNow,
        }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "保存公告失败");
      setTitle("");
      setContent("");
      setPinned(false);
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "提交失败");
    } finally {
      setSubmitting(false);
    }
  };

  const changeStatus = async (id: string, action: "publish" | "archive") => {
    const res = await fetch(`/api/ops/announcements/${id}/${action}`, { method: "POST" });
    if (res.ok) {
      await load();
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight flex items-center gap-2">
            <Megaphone className="size-5 text-primary" />
            全端公告与通知触达中心
          </h1>
          <p className="text-xs text-muted-foreground mt-1">
            发布系统通知、维护公告与教学活动；已发布公告实时同步至学生端与教师端通知中心
          </p>
        </div>
        <Button size="sm" variant="outline" onClick={() => void load()} disabled={loading}>
          <RefreshCw className="size-3.5 mr-1" /> 刷新
        </Button>
      </div>

      {error && (
        <div className="rounded-md border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-xs text-rose-700">
          {error}
        </div>
      )}

      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="text-sm font-medium">撰写新公告</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
            <Input
              className="sm:col-span-2"
              placeholder="公告标题（如：2027 春季实训营算力扩容通知）"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
            <select
              className="h-9 rounded-md border bg-background px-3 text-sm"
              value={category}
              onChange={(e) => setCategory(e.target.value)}
            >
              <option value="SYSTEM">系统公告</option>
              <option value="MAINTENANCE">维护通知</option>
              <option value="ACTIVITY">竞赛/活动</option>
              <option value="COURSE">课程更新</option>
            </select>
            <select
              className="h-9 rounded-md border bg-background px-3 text-sm"
              value={priority}
              onChange={(e) => setPriority(e.target.value)}
            >
              <option value="NORMAL">普通</option>
              <option value="IMPORTANT">重要</option>
              <option value="URGENT">紧急</option>
            </select>
          </div>
          <textarea
            rows={3}
            className="w-full rounded-md border bg-background px-3 py-2 text-sm"
            placeholder="请输入公告正文内容…"
            value={content}
            onChange={(e) => setContent(e.target.value)}
          />
          <div className="flex flex-wrap items-center justify-between gap-2">
            <label className="flex items-center gap-2 text-xs text-muted-foreground cursor-pointer">
              <input
                type="checkbox"
                checked={pinned}
                onChange={(e) => setPinned(e.target.checked)}
              />
              置顶展示
            </label>
            <div className="flex items-center gap-2">
              <Button
                size="sm"
                variant="outline"
                onClick={() => void handleCreate(false)}
                disabled={submitting}
              >
                存为草稿
              </Button>
              <Button size="sm" onClick={() => void handleCreate(true)} disabled={submitting}>
                <Send className="size-3.5 mr-1" /> 立即发布
              </Button>
            </div>
          </div>
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-sm font-medium">公告台账（{rows.length}）</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          {rows.map((row) => (
            <div key={row.id} className="rounded-lg border p-3.5 flex flex-col gap-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  {row.pinned && <Pin className="size-3.5 text-amber-500" />}
                  <span className="font-medium text-sm">{row.title}</span>
                  <Badge variant="outline">{row.category}</Badge>
                  <Badge variant={row.priority === "URGENT" ? "destructive" : "secondary"}>
                    {row.priority}
                  </Badge>
                  <Badge variant={row.status === "PUBLISHED" ? "default" : "outline"}>
                    {row.status}
                  </Badge>
                </div>
                <div className="flex items-center gap-2 text-xs">
                  <span className="text-muted-foreground">已读 {row.read_count ?? 0} 人</span>
                  {row.status !== "PUBLISHED" && (
                    <Button
                      size="sm"
                      variant="outline"
                      className="h-7 text-xs"
                      onClick={() => void changeStatus(row.id, "publish")}
                    >
                      发布
                    </Button>
                  )}
                  {row.status === "PUBLISHED" && (
                    <Button
                      size="sm"
                      variant="outline"
                      className="h-7 text-xs"
                      onClick={() => void changeStatus(row.id, "archive")}
                    >
                      下线归档
                    </Button>
                  )}
                </div>
              </div>
              <p className="text-xs text-muted-foreground whitespace-pre-wrap">{row.content}</p>
            </div>
          ))}
          {!loading && rows.length === 0 && (
            <p className="py-8 text-center text-xs text-muted-foreground">暂无公告记录</p>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
