"use client";
import { SelectField, TextareaField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useMemo, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { FlaskConical, Plus, RefreshCw, Upload, Archive } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

interface ExperimentTemplate {
  id: string;
  courseId?: string | null;
  title: string;
  type?: string | null;
  imageId?: string | null;
  imageName?: string | null;
  datasetId?: string | null;
  datasetName?: string | null;
  cpuMilli: number;
  memoryMb: number;
  gpu: number;
  instructions?: string | null;
  status: string;
}

interface CourseOption {
  id: string;
  name: string;
}

interface LabImage {
  id: string;
  name: string;
  tag?: string | null;
}

const EMPTY_FORM = {
  title: "",
  courseId: "",
  type: "JUPYTER",
  imageId: "",
  cpuMilli: "2000",
  memoryMb: "4096",
  gpu: "0",
  instructions: "",
};

const STATUS_LABEL_KEYS: Record<string, string> = {
  DRAFT: "statusDraft",
  PUBLISHED: "statusPublished",
  ARCHIVED: "statusArchived",
};

export function AdminExperimentsContent() {
  const t = getTranslations("Admin.experiments");
  const [templates, setTemplates] = useState<ExperimentTemplate[]>([]);
  const [courses, setCourses] = useState<CourseOption[]>([]);
  const [coursesTotal, setCoursesTotal] = useState(0);
  const [images, setImages] = useState<LabImage[]>([]);
  const [total, setTotal] = useState(0);
  const [statusFilter, setStatusFilter] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [actionId, setActionId] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form, setForm] = useState(EMPTY_FORM);

  const courseNames = useMemo(() => {
    const map = new Map<string, string>();
    for (const course of courses) map.set(course.id, course.name);
    return map;
  }, [courses]);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const query = statusFilter ? `?status=${encodeURIComponent(statusFilter)}&pageSize=100` : "?pageSize=100";
      const [templatesRes, coursesRes, imagesRes] = await Promise.all([
        fetch(`/api/admin/lab/experiment-templates${query}`, { cache: "no-store", credentials: "include" }),
        fetch("/api/admin/courses?pageSize=100", { cache: "no-store", credentials: "include" }),
        fetch("/api/admin/lab/lab-images", { cache: "no-store", credentials: "include" }),
      ]);
      const [templatesBody, coursesBody, imagesBody] = await Promise.all([
        templatesRes.json(),
        coursesRes.json(),
        imagesRes.json(),
      ]);
      if (templatesRes.ok) {
        setTemplates(Array.isArray(templatesBody.items) ? templatesBody.items : []);
        setTotal(typeof templatesBody.total === "number" ? templatesBody.total : 0);
      } else {
        setError(templatesBody.message ?? t("loadTemplatesFailed"));
      }
      if (coursesRes.ok && Array.isArray(coursesBody.items)) {
        setCourses(coursesBody.items);
        // 课程接口单页上限 100（后端 clamp 到 [1,100]）；记录 total 以便在渲染处显式提示截断
        setCoursesTotal(typeof coursesBody.total === "number" ? coursesBody.total : coursesBody.items.length);
      }
      if (imagesRes.ok && Array.isArray(imagesBody)) setImages(imagesBody);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [statusFilter, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadAll();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadAll]);

  async function submit() {
    // 原实现用 `Number(x) || 默认值` 静默兜底：输入 "abc" 会被悄悄换成 2000/4096/0。
    // 表单输入非法必须显式报错，不能假装用户填对了（与 maxTokens 同一类问题）。
    const cpuMilli = Number(form.cpuMilli);
    const memoryMb = Number(form.memoryMb);
    const gpu = Number(form.gpu);
    if (!Number.isInteger(cpuMilli) || cpuMilli <= 0) {
      setError(t("invalidCpu"));
      setSuccess("");
      return;
    }
    if (!Number.isInteger(memoryMb) || memoryMb <= 0) {
      setError(t("invalidMemory"));
      setSuccess("");
      return;
    }
    if (!Number.isInteger(gpu) || gpu < 0) {
      setError(t("invalidGpu"));
      setSuccess("");
      return;
    }
    setSubmitting(true);
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/admin/lab/experiment-templates", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          courseId: form.courseId,
          chapterId: null,
          title: form.title.trim(),
          type: form.type,
          imageId: form.imageId || null,
          datasetId: null,
          cpuMilli,
          memoryMb,
          gpu,
          instructions: form.instructions.trim() || null,
        }),
      });
      const body = await response.json();
      if (!response.ok) throw new Error(body.message ?? t("createFailed"));
      setSuccess(t("created"));
      setFormOpen(false);
      setForm(EMPTY_FORM);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("createFailed"));
    } finally {
      setSubmitting(false);
    }
  }

  async function changeStatus(template: ExperimentTemplate, action: "publish" | "archive") {
    setActionId(template.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/admin/lab/experiment-templates/${template.id}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) throw new Error(body.message ?? t("updateStatusFailed"));
      setSuccess(t(action === "publish" ? "published" : "archived"));
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("updateStatusFailed"));
    } finally {
      setActionId(null);
    }
  }

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle", { total })}</p>
        </div>
        <div className="flex gap-2">
          <Button variant="outline" className="gap-2" onClick={() => void loadAll()} disabled={loading}>
            <RefreshCw className="size-4" /> {t("refresh")}
          </Button>
          <Button className="gap-2" onClick={() => { setFormOpen(true); setError(""); setSuccess(""); }}>
            <Plus className="size-4" /> {t("createExperiment")}
          </Button>
        </div>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      <div className="flex gap-3">
        <SelectField
          value={statusFilter}
          onChange={(event) => setStatusFilter(event.target.value)}
          className="h-9 w-40 rounded-lg border border-input bg-background px-3 text-sm"
        >
          <option value="">{t("allStatuses")}</option>
          <option value="DRAFT">{t("statusDraft")}</option>
          <option value="PUBLISHED">{t("statusPublished")}</option>
          <option value="ARCHIVED">{t("statusArchived")}</option>
        </SelectField>
      </div>

      {/* 接口单页上限 100 条：截断必须显式说明，不能让管理员以为这就是全部 */}
      {!loading && total > templates.length && (
        <p className="text-xs text-muted-foreground">
          {t("truncatedHint", { shown: templates.length, total })}
        </p>
      )}

      {formOpen && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">{t("panelTitle")}</h2>
              <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>{t("close")}</Button>
            </div>
            <div className="grid gap-3 md:grid-cols-2">
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("fieldTitle")}</span>
                <Input value={form.title} onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))} placeholder={t("titlePlaceholder")} />
              </label>
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("fieldCourse")}</span>
                <SelectField
                  value={form.courseId}
                  onChange={(e) => setForm((f) => ({ ...f, courseId: e.target.value }))}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="">{t("selectCourse")}</option>
                  {courses.map((course) => (
                    <option key={course.id} value={course.id}>{course.name}</option>
                  ))}
                </SelectField>
                {coursesTotal > courses.length && (
                  <p className="text-xs text-muted-foreground">
                    {t("courseTruncated", { shown: courses.length, totalCourses: coursesTotal })}
                  </p>
                )}
              </label>
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("fieldType")}</span>
                <SelectField
                  value={form.type}
                  onChange={(e) => setForm((f) => ({ ...f, type: e.target.value }))}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="JUPYTER">Jupyter Notebook</option>
                  <option value="VSCODE">VS Code</option>
                  <option value="TERMINAL">{t("typeTerminal")}</option>
                </SelectField>
              </label>
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("fieldImage")}</span>
                <SelectField
                  value={form.imageId}
                  onChange={(e) => setForm((f) => ({ ...f, imageId: e.target.value }))}
                  className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                >
                  <option value="">{t("imageNone")}</option>
                  {images.map((image) => (
                    <option key={image.id} value={image.id}>
                      {image.name}{image.tag ? `:${image.tag}` : ""}
                    </option>
                  ))}
                </SelectField>
              </label>
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("fieldCpu")}</span>
                <Input value={form.cpuMilli} onChange={(e) => setForm((f) => ({ ...f, cpuMilli: e.target.value }))} />
              </label>
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("fieldMemory")}</span>
                <Input value={form.memoryMb} onChange={(e) => setForm((f) => ({ ...f, memoryMb: e.target.value }))} />
              </label>
              <label className="space-y-1.5">
                <span className="text-xs font-medium text-muted-foreground">{t("fieldGpu")}</span>
                <Input value={form.gpu} onChange={(e) => setForm((f) => ({ ...f, gpu: e.target.value }))} />
              </label>
            </div>
            <label className="block space-y-1.5">
              <span className="text-xs font-medium text-muted-foreground">{t("fieldInstructions")}</span>
              <TextareaField
                value={form.instructions}
                onChange={(e) => setForm((f) => ({ ...f, instructions: e.target.value }))}
                className="min-h-20 w-full rounded-lg border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
                placeholder={t("instructionsPlaceholder")}
              />
            </label>
            <div className="flex justify-end">
              <Button onClick={() => void submit()} disabled={submitting || !form.title.trim() || !form.courseId}>
                {t("submitCreate")}
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      {loading ? (
        <p className="py-10 text-center text-sm text-muted-foreground">{t("loading")}</p>
      ) : templates.length === 0 ? (
        <p className="rounded-xl border border-dashed py-12 text-center text-sm text-muted-foreground">
          {t("empty")}{courses.length === 0 && t("emptyNeedCourse")}
        </p>
      ) : (
        <div className="space-y-3">
          {templates.map((template) => (
            <Card key={template.id}>
              <CardContent className="flex items-center gap-4 p-4">
                <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950">
                  <FlaskConical className="size-6 text-green-600 dark:text-green-400" />
                </div>
                <div className="min-w-0 flex-1">
                  <div className="flex items-center gap-2">
                    <h3 className="truncate text-sm font-semibold">{template.title}</h3>
                    <Badge
                      variant={template.status === "PUBLISHED" ? "default" : "secondary"}
                      className="shrink-0 text-[10px]"
                    >
                      {STATUS_LABEL_KEYS[template.status] ? t(STATUS_LABEL_KEYS[template.status]) : template.status}
                    </Badge>
                  </div>
                  <p className="mt-0.5 truncate text-xs text-muted-foreground">
                    {courseNames.get(template.courseId ?? "") ?? t("noCourse")}
                    {template.type ? ` · ${template.type}` : ""}
                    {template.imageName ? ` · ${t("imagePrefix", { name: template.imageName })}` : ` · ${t("imageUnset")}`}
                    {template.datasetName ? ` · ${t("datasetPrefix", { name: template.datasetName })}` : ""}
                  </p>
                </div>
                <div className="hidden shrink-0 items-center gap-6 text-center sm:flex">
                  <div>
                    <p className="text-sm font-bold">{t("coresUnit", { count: (template.cpuMilli / 1000).toFixed(1) })}</p>
                    <p className="text-xs text-muted-foreground">CPU</p>
                  </div>
                  <div>
                    <p className="text-sm font-bold">{template.memoryMb} MB</p>
                    <p className="text-xs text-muted-foreground">{t("memoryLabel")}</p>
                  </div>
                  <div>
                    <p className="text-sm font-bold">{template.gpu}</p>
                    <p className="text-xs text-muted-foreground">GPU</p>
                  </div>
                </div>
                <div className="flex shrink-0 gap-1">
                  {template.status !== "PUBLISHED" && (
                    <Button
                      variant="ghost"
                      size="icon"
                      className="size-8 text-green-600"
                      title={t("actionPublish")}
                      disabled={actionId !== null}
                      onClick={() => void changeStatus(template, "publish")}
                    >
                      <Upload className="size-4" />
                    </Button>
                  )}
                  {template.status !== "ARCHIVED" && (
                    <Button
                      variant="ghost"
                      size="icon"
                      className="size-8 text-destructive"
                      title={t("actionArchive")}
                      disabled={actionId !== null}
                      onClick={() => void changeStatus(template, "archive")}
                    >
                      <Archive className="size-4" />
                    </Button>
                  )}
                </div>
              </CardContent>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
}
