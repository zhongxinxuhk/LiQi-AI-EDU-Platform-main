"use client";

import { useCallback, useEffect, useState } from "react";
import { Headphones, MessageSquare, RefreshCw } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface TicketRow {
  id: string;
  ticket_no: string;
  category: string;
  priority: string;
  status: string;
  title: string;
  description: string;
  reporter_name?: string;
  assignee_name?: string;
  reply_count?: number;
  created_at?: string;
}

interface TicketReply {
  id: string;
  author_name: string;
  author_role: string;
  content: string;
  created_at: string;
}

interface TicketDetail extends TicketRow {
  replies: TicketReply[];
}

export default function AdminTicketsPage() {
  const [rows, setRows] = useState<TicketRow[]>([]);
  const [selected, setSelected] = useState<TicketDetail | null>(null);
  const [replyText, setReplyText] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async (st?: string) => {
    setLoading(true);
    setError(null);
    try {
      const qs = st ? `?status=${encodeURIComponent(st)}` : "";
      const res = await fetch(`/api/ops/tickets${qs}`, { cache: "no-store" });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "加载工单失败");
      setRows(Array.isArray(data) ? (data as TicketRow[]) : []);
    } catch (e) {
      setError(e instanceof Error ? e.message : "加载失败");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const t = setTimeout(() => {
      void load(statusFilter);
    }, 0);
    return () => clearTimeout(t);
  }, [load, statusFilter]);

  const openDetail = async (id: string) => {
    const res = await fetch(`/api/ops/tickets/${id}`, { cache: "no-store" });
    if (res.ok) {
      setSelected((await res.json()) as TicketDetail);
    }
  };

  const sendReply = async () => {
    if (!selected || !replyText.trim()) return;
    const res = await fetch(`/api/ops/tickets/${selected.id}/reply`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ content: replyText.trim() }),
    });
    if (res.ok) {
      setReplyText("");
      setSelected((await res.json()) as TicketDetail);
      await load(statusFilter);
    }
  };

  const setTicketStatus = async (id: string, status: string) => {
    const res = await fetch(`/api/ops/tickets/${id}/status`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ status }),
    });
    if (res.ok) {
      setSelected((await res.json()) as TicketDetail);
      await load(statusFilter);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight flex items-center gap-2">
            <Headphones className="size-5 text-primary" />
            师生工单与客服处理中心
          </h1>
          <p className="text-xs text-muted-foreground mt-1">
            受理账号申诉、实验环境异常与课程配额咨询，完整留存跟进记录与处理状态
          </p>
        </div>
        <div className="flex items-center gap-2">
          <select
            className="h-8 rounded-md border bg-background px-2.5 text-xs"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
          >
            <option value="">全部状态</option>
            <option value="OPEN">待受理 (OPEN)</option>
            <option value="IN_PROGRESS">处理中 (IN_PROGRESS)</option>
            <option value="RESOLVED">已解决 (RESOLVED)</option>
            <option value="CLOSED">已关闭 (CLOSED)</option>
          </select>
          <Button size="sm" variant="outline" onClick={() => void load(statusFilter)} disabled={loading}>
            <RefreshCw className="size-3.5 mr-1" /> 刷新
          </Button>
        </div>
      </div>

      {error && (
        <div className="rounded-md border border-rose-500/40 bg-rose-500/10 px-3 py-2 text-xs text-rose-700">
          {error}
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <Card className="lg:col-span-7">
          <CardHeader className="pb-2">
            <CardTitle className="text-sm font-medium">工单列表（{rows.length}）</CardTitle>
          </CardHeader>
          <CardContent className="space-y-2.5">
            {rows.map((row) => (
              <button
                key={row.id}
                type="button"
                onClick={() => void openDetail(row.id)}
                className="w-full text-left rounded-lg border p-3 hover:bg-accent/40 transition-colors"
              >
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2 min-w-0">
                    <span className="font-mono text-[11px] text-muted-foreground">{row.ticket_no}</span>
                    <span className="font-medium text-sm truncate">{row.title}</span>
                  </div>
                  <div className="flex items-center gap-1.5 shrink-0">
                    <Badge variant="outline">{row.category}</Badge>
                    <Badge variant={row.status === "OPEN" ? "destructive" : "secondary"}>
                      {row.status}
                    </Badge>
                  </div>
                </div>
                <div className="mt-1.5 flex items-center justify-between text-[11px] text-muted-foreground">
                  <span>提交人：{row.reporter_name || "匿名"} · 处理人：{row.assignee_name || "未分派"}</span>
                  <span className="flex items-center gap-1">
                    <MessageSquare className="size-3" /> {row.reply_count ?? 0}
                  </span>
                </div>
              </button>
            ))}
            {!loading && rows.length === 0 && (
              <p className="py-8 text-center text-xs text-muted-foreground">当前无工单记录</p>
            )}
          </CardContent>
        </Card>

        <Card className="lg:col-span-5">
          <CardHeader className="pb-2">
            <CardTitle className="text-sm font-medium">
              {selected ? `工单详情 · ${selected.ticket_no}` : "选择左侧工单查看详情"}
            </CardTitle>
          </CardHeader>
          <CardContent>
            {!selected ? (
              <p className="py-10 text-center text-xs text-muted-foreground">点击左侧任一工单进入处理</p>
            ) : (
              <div className="space-y-3">
                <div className="space-y-1">
                  <div className="font-medium text-sm">{selected.title}</div>
                  <p className="text-xs text-muted-foreground whitespace-pre-wrap">{selected.description}</p>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  <Button
                    size="sm"
                    variant="outline"
                    className="h-7 text-xs"
                    onClick={() => void setTicketStatus(selected.id, "IN_PROGRESS")}
                  >
                    标记处理中
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    className="h-7 text-xs"
                    onClick={() => void setTicketStatus(selected.id, "RESOLVED")}
                  >
                    标记已解决
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    className="h-7 text-xs"
                    onClick={() => void setTicketStatus(selected.id, "CLOSED")}
                  >
                    关闭工单
                  </Button>
                </div>
                <div className="border-t pt-3 space-y-2 max-h-60 overflow-y-auto">
                  {(selected.replies ?? []).map((r) => (
                    <div key={r.id} className="rounded-md bg-muted/50 p-2.5 text-xs">
                      <div className="flex items-center justify-between text-[11px] text-muted-foreground mb-1">
                        <span>{r.author_name} ({r.author_role})</span>
                      </div>
                      <p className="whitespace-pre-wrap">{r.content}</p>
                    </div>
                  ))}
                </div>
                <div className="flex gap-2">
                  <Input
                    value={replyText}
                    onChange={(e) => setReplyText(e.target.value)}
                    placeholder="输入客服回复内容…"
                    className="text-xs"
                  />
                  <Button size="sm" onClick={() => void sendReply()}>
                    回复
                  </Button>
                </div>
              </div>
            )}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
