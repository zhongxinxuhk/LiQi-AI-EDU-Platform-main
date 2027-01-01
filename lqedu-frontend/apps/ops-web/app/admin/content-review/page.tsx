"use client";

import { useCallback, useEffect, useState } from "react";
import { CheckCircle2, RefreshCw, ShieldCheck, Star, XCircle } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface ReviewRow {
  id: string;
  content_type: string;
  content_id: string;
  content_title: string;
  submitter_name: string;
  status: string;
  featured: boolean;
  tags?: string;
  reviewer_name?: string;
  review_comment?: string;
}

export default function AdminContentReviewPage() {
  const [rows, setRows] = useState<ReviewRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [newTitle, setNewTitle] = useState("");
  const [newType, setNewType] = useState("LAB_TEMPLATE");
  const [newTags, setNewTags] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetch("/api/ops/reviews", { cache: "no-store" });
      const data = await res.json();
      if (!res.ok) throw new Error(data?.message || "加载审核队列失败");
      setRows(Array.isArray(data) ? (data as ReviewRow[]) : []);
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

  const submitItem = async () => {
    if (!newTitle.trim()) return;
    const res = await fetch("/api/ops/reviews", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        contentType: newType,
        contentTitle: newTitle.trim(),
        tags: newTags.trim() || undefined,
      }),
    });
    if (res.ok) {
      setNewTitle("");
      setNewTags("");
      await load();
    }
  };

  const decide = async (id: string, action: "approve" | "reject", featured = false) => {
    const res = await fetch(`/api/ops/reviews/${id}/${action}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        comment: action === "approve" ? "内容合规，准予上架" : "内容不完整，请补充后重新提交",
        featured,
      }),
    });
    if (res.ok) {
      await load();
    }
  };

  const toggleFeature = async (row: ReviewRow) => {
    const res = await fetch(`/api/ops/reviews/${row.id}/feature`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ featured: !row.featured }),
    });
    if (res.ok) {
      await load();
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight flex items-center gap-2">
            <ShieldCheck className="size-5 text-primary" />
            教学资产内容审核与精选运营
          </h1>
          <p className="text-xs text-muted-foreground mt-1">
            审核教师提交的公开课程模板与实验模板，控制上架状态与全平台精选推荐位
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
          <CardTitle className="text-sm font-medium">登记待审教学资产</CardTitle>
        </CardHeader>
        <CardContent>
          <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
            <select
              className="h-9 rounded-md border bg-background px-3 text-sm"
              value={newType}
              onChange={(e) => setNewType(e.target.value)}
            >
              <option value="LAB_TEMPLATE">实验模板</option>
              <option value="COURSE_TEMPLATE">课程模板</option>
            </select>
            <Input
              placeholder="资产标题（如：大模型 LoRA 微调实验）"
              value={newTitle}
              onChange={(e) => setNewTitle(e.target.value)}
            />
            <Input
              placeholder="标签（逗号分隔，如 PyTorch,大模型）"
              value={newTags}
              onChange={(e) => setNewTags(e.target.value)}
            />
            <Button onClick={() => void submitItem()}>提交审核</Button>
          </div>
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-sm font-medium">审核台账（{rows.length}）</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          {rows.map((row) => (
            <div key={row.id} className="rounded-lg border p-3.5 flex flex-wrap items-center justify-between gap-3">
              <div className="space-y-1">
                <div className="flex items-center gap-2">
                  <Badge variant="outline">{row.content_type}</Badge>
                  <span className="font-medium text-sm">{row.content_title}</span>
                  {row.featured && (
                    <Badge className="bg-amber-500 text-white">
                      <Star className="size-3 mr-0.5" /> 精选推荐
                    </Badge>
                  )}
                  <Badge variant={row.status === "APPROVED" ? "default" : "secondary"}>
                    {row.status}
                  </Badge>
                </div>
                <div className="text-xs text-muted-foreground">
                  提交人：{row.submitter_name}
                  {row.tags ? ` · 标签：${row.tags}` : ""}
                  {row.review_comment ? ` · 意见：${row.review_comment}` : ""}
                </div>
              </div>
              <div className="flex items-center gap-2">
                {row.status === "PENDING" && (
                  <>
                    <Button
                      size="sm"
                      variant="outline"
                      className="h-7 text-xs"
                      onClick={() => void decide(row.id, "approve", false)}
                    >
                      <CheckCircle2 className="size-3.5 mr-1 text-emerald-600" /> 通过上架
                    </Button>
                    <Button
                      size="sm"
                      variant="outline"
                      className="h-7 text-xs"
                      onClick={() => void decide(row.id, "reject", false)}
                    >
                      <XCircle className="size-3.5 mr-1 text-rose-600" /> 驳回
                    </Button>
                  </>
                )}
                {row.status === "APPROVED" && (
                  <Button
                    size="sm"
                    variant="outline"
                    className="h-7 text-xs"
                    onClick={() => void toggleFeature(row)}
                  >
                    <Star className="size-3.5 mr-1" /> {row.featured ? "取消精选" : "设为精选"}
                  </Button>
                )}
              </div>
            </div>
          ))}
          {!loading && rows.length === 0 && (
            <p className="py-8 text-center text-xs text-muted-foreground">暂无待审内容</p>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
