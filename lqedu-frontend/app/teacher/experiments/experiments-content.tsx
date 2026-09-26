"use client";

import { useCallback, useEffect, useState } from "react";
import { useTranslations } from "@/lib/static-translations";
import {
  FlaskConical,
  Box,
  Database,
  Plus,
  Archive,
  Upload,
  Ban,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

type TabKey = "experiments" | "images" | "datasets";

interface TeacherCourseOption {
  id: string;
  name: string;
}

interface ExperimentTemplate {
  id: string;
  courseId: string;
  chapterId?: string | null;
  title: string;
  type: string;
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

interface LabImage {
  id: string;
  name: string;
  tag: string;
  framework?: string | null;
  dockerRef?: string | null;
  description?: string | null;
  status: string;
}

interface Dataset {
  id: string;
  name: string;
  scope: string;
  courseId?: string | null;
  version: number;
  description?: string | null;
  status: string;
}

const TYPE_LABELS: Record<string, string> = {
  CODING: "代码实验",
  TRAINING: "模型训练",
  DATA: "数据实验",
  AI: "AI 实验",
};

const STATUS_LABELS: Record<string, string> = {
  DRAFT: "草稿",
  PUBLISHED: "已发布",
  ARCHIVED: "已归档",
  DEPRECATED: "已废弃",
};

export default function ExperimentsContent() {
  const t = useTranslations("Teacher.experiments");
  const [tab, setTab] = useState<TabKey>("experiments");
  const [courses, setCourses] = useState<TeacherCourseOption[]>([]);
  const [experiments, setExperiments] = useState<ExperimentTemplate[]>([]);
  const [images, setImages] = useState<LabImage[]>([]);
  const [datasets, setDatasets] = useState<Dataset[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [actionId, setActionId] = useState<string | null>(null);

  const [expForm, setExpForm] = useState({
    title: "", type: "CODING", courseId: "", imageId: "", datasetId: "",
    cpuMilli: "1000", memoryMb: "2048", gpu: "0", instructions: "",
  });
  const [imageForm, setImageForm] = useState({ name: "", tag: "latest", framework: "", dockerRef: "", description: "" });
  const [datasetForm, setDatasetForm] = useState({ name: "", scope: "PUBLIC", courseId: "", description: "" });
  const [formOpen, setFormOpen] = useState(false);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [coursesRes, expRes, imagesRes, datasetsRes] = await Promise.all([
        fetch("/api/teacher/courses", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/lab/experiments?pageSize=100", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/lab/images", { cache: "no-store", credentials: "include" }),
        fetch("/api/teacher/lab/datasets", { cache: "no-store", credentials: "include" }),
      ]);
      const [coursesBody, expBody, imagesBody, datasetsBody] = await Promise.all([
        coursesRes.json(), expRes.json(), imagesRes.json(), datasetsRes.json(),
      ]);
      if (!coursesRes.ok || !expRes.ok || !imagesRes.ok || !datasetsRes.ok) {
        throw new Error((expBody.message ?? coursesBody.message ?? "加载数据失败。"));
      }
      setCourses(Array.isArray(coursesBody) ? coursesBody : []);
      setExperiments(Array.isArray(expBody.items) ? expBody.items : []);
      setImages(Array.isArray(imagesBody) ? imagesBody : []);
      setDatasets(Array.isArray(datasetsBody) ? datasetsBody : []);
      if (!expForm.courseId && Array.isArray(coursesBody) && coursesBody.length > 0) {
        setExpForm((f) => ({ ...f, courseId: coursesBody[0].id }));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "加载数据失败。");
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadAll();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadAll]);

  function openForm() {
    setFormOpen(true);
    setError("");
    setSuccess("");
  }

  async function submitExperiment() {
    setActionId("create-exp");
    setError("");
    setSuccess("");
    try {
      const payload = {
        courseId: expForm.courseId || null,
        chapterId: null,
        title: expForm.title.trim(),
        type: expForm.type,
        imageId: expForm.imageId || null,
        datasetId: expForm.datasetId || null,
        cpuMilli: Number(expForm.cpuMilli) || 1000,
        memoryMb: Number(expForm.memoryMb) || 2048,
        gpu: Number(expForm.gpu) || 0,
        instructions: expForm.instructions.trim() || null,
      };
      const response = await fetch("/api/teacher/lab/experiments", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "创建实验模板失败。");
      }
      setSuccess("实验模板已创建。");
      setFormOpen(false);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "创建实验模板失败。");
    } finally {
      setActionId(null);
    }
  }

  async function submitImage() {
    setActionId("create-image");
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/teacher/lab/images", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: imageForm.name.trim(),
          tag: imageForm.tag.trim() || "latest",
          framework: imageForm.framework.trim() || null,
          dockerRef: imageForm.dockerRef.trim() || null,
          description: imageForm.description.trim() || null,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "创建镜像失败。");
      }
      setSuccess("镜像已创建（真实构建待容器环境接入）。");
      setFormOpen(false);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "创建镜像失败。");
    } finally {
      setActionId(null);
    }
  }

  async function submitDataset() {
    setActionId("create-dataset");
    setError("");
    setSuccess("");
    try {
      const response = await fetch("/api/teacher/lab/datasets", {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: datasetForm.name.trim(),
          scope: datasetForm.scope,
          courseId: datasetForm.scope === "COURSE" ? datasetForm.courseId || null : null,
          bucketRef: null,
          description: datasetForm.description.trim() || null,
        }),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "创建数据集失败。");
      }
      setSuccess("数据集已创建（文件上传待对象存储接入）。");
      setFormOpen(false);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "创建数据集失败。");
    } finally {
      setActionId(null);
    }
  }

  async function changeExperimentStatus(item: ExperimentTemplate, action: "publish" | "archive") {
    setActionId(item.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/lab/experiments/${item.id}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "更新实验模板失败。");
      }
      setSuccess(action === "publish" ? "实验模板已发布。" : "实验模板已归档。");
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "更新实验模板失败。");
    } finally {
      setActionId(null);
    }
  }

  async function changeImageStatus(item: LabImage, action: "publish" | "deprecate") {
    setActionId(item.id);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/lab/images/${item.id}/${action}`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? "更新镜像状态失败。");
      }
      setSuccess(action === "publish" ? "镜像已发布。" : "镜像已废弃。");
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : "更新镜像状态失败。");
    } finally {
      setActionId(null);
    }
  }

  const tabs: { key: TabKey; label: string; icon: typeof FlaskConical }[] = [
    { key: "experiments", label: "实验模板", icon: FlaskConical },
    { key: "images", label: "实验镜像", icon: Box },
    { key: "datasets", label: "数据集", icon: Database },
  ];

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold">{t("title")}</h1>
          <p className="text-sm text-muted-foreground">{t("subtitle")}</p>
        </div>
        <Button className="gap-2" onClick={openForm}>
          <Plus className="size-4" />
          {tab === "experiments" ? t("createExperiment") : tab === "images" ? "创建镜像" : "创建数据集"}
        </Button>
      </div>

      <div className="flex gap-2">
        {tabs.map((item) => {
          const Icon = item.icon;
          return (
            <Button
              key={item.key}
              variant={tab === item.key ? "default" : "outline"}
              size="sm"
              className="gap-1"
              onClick={() => {
                setTab(item.key);
                setFormOpen(false);
              }}
            >
              <Icon className="size-3.5" /> {item.label}
            </Button>
          );
        })}
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {formOpen && (
        <Card>
          <CardContent className="space-y-4 p-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold">
                {tab === "experiments" ? "创建实验模板" : tab === "images" ? "创建实验镜像" : "创建数据集"}
              </h2>
              <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>关闭</Button>
            </div>

            {tab === "experiments" && (
              <>
                <div className="grid gap-3 md:grid-cols-3">
                  <Field label="实验名称（必填）" value={expForm.title} onChange={(v) => setExpForm((f) => ({ ...f, title: v }))} />
                  <label className="space-y-1.5">
                    <span className="text-xs font-medium text-muted-foreground">实验类型</span>
                    <select
                      value={expForm.type}
                      onChange={(e) => setExpForm((f) => ({ ...f, type: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                      {Object.entries(TYPE_LABELS).map(([value, label]) => (
                        <option key={value} value={value}>{label}</option>
                      ))}
                    </select>
                  </label>
                  <label className="space-y-1.5">
                    <span className="text-xs font-medium text-muted-foreground">所属课程（必填）</span>
                    <select
                      value={expForm.courseId}
                      onChange={(e) => setExpForm((f) => ({ ...f, courseId: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                      <option value="">请选择课程</option>
                      {courses.map((course) => (
                        <option key={course.id} value={course.id}>{course.name}</option>
                      ))}
                    </select>
                  </label>
                  <label className="space-y-1.5">
                    <span className="text-xs font-medium text-muted-foreground">运行镜像</span>
                    <select
                      value={expForm.imageId}
                      onChange={(e) => setExpForm((f) => ({ ...f, imageId: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                      <option value="">不绑定镜像</option>
                      {images.map((image) => (
                        <option key={image.id} value={image.id}>{image.name}:{image.tag}</option>
                      ))}
                    </select>
                  </label>
                  <label className="space-y-1.5">
                    <span className="text-xs font-medium text-muted-foreground">挂载数据集</span>
                    <select
                      value={expForm.datasetId}
                      onChange={(e) => setExpForm((f) => ({ ...f, datasetId: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                      <option value="">不挂载数据集</option>
                      {datasets.map((dataset) => (
                        <option key={dataset.id} value={dataset.id}>{dataset.name}</option>
                      ))}
                    </select>
                  </label>
                  <Field label="CPU（毫核）" type="number" value={expForm.cpuMilli} onChange={(v) => setExpForm((f) => ({ ...f, cpuMilli: v }))} />
                  <Field label="内存（MB）" type="number" value={expForm.memoryMb} onChange={(v) => setExpForm((f) => ({ ...f, memoryMb: v }))} />
                  <Field label="GPU（卡）" type="number" value={expForm.gpu} onChange={(v) => setExpForm((f) => ({ ...f, gpu: v }))} />
                </div>
                <Field label="实验说明" value={expForm.instructions} onChange={(v) => setExpForm((f) => ({ ...f, instructions: v }))} />
                <div className="flex justify-end">
                  <Button onClick={() => void submitExperiment()} disabled={actionId !== null || !expForm.title.trim() || !expForm.courseId}>
                    创建实验模板
                  </Button>
                </div>
              </>
            )}

            {tab === "images" && (
              <>
                <div className="grid gap-3 md:grid-cols-2">
                  <Field label="镜像名称（必填）" value={imageForm.name} onChange={(v) => setImageForm((f) => ({ ...f, name: v }))} />
                  <Field label="标签" value={imageForm.tag} onChange={(v) => setImageForm((f) => ({ ...f, tag: v }))} />
                  <Field label="框架" value={imageForm.framework} onChange={(v) => setImageForm((f) => ({ ...f, framework: v }))} />
                  <Field label="镜像地址（预留，可空）" value={imageForm.dockerRef} onChange={(v) => setImageForm((f) => ({ ...f, dockerRef: v }))} />
                </div>
                <Field label="描述" value={imageForm.description} onChange={(v) => setImageForm((f) => ({ ...f, description: v }))} />
                <div className="flex justify-end">
                  <Button onClick={() => void submitImage()} disabled={actionId !== null || !imageForm.name.trim()}>
                    创建镜像
                  </Button>
                </div>
              </>
            )}

            {tab === "datasets" && (
              <>
                <div className="grid gap-3 md:grid-cols-3">
                  <Field label="数据集名称（必填）" value={datasetForm.name} onChange={(v) => setDatasetForm((f) => ({ ...f, name: v }))} />
                  <label className="space-y-1.5">
                    <span className="text-xs font-medium text-muted-foreground">访问范围</span>
                    <select
                      value={datasetForm.scope}
                      onChange={(e) => setDatasetForm((f) => ({ ...f, scope: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                      <option value="PUBLIC">公开</option>
                      <option value="COURSE">课程可见</option>
                      <option value="TEAM">团队可见</option>
                      <option value="PRIVATE">个人私有</option>
                    </select>
                  </label>
                  {datasetForm.scope === "COURSE" && (
                    <label className="space-y-1.5">
                      <span className="text-xs font-medium text-muted-foreground">所属课程</span>
                      <select
                        value={datasetForm.courseId}
                        onChange={(e) => setDatasetForm((f) => ({ ...f, courseId: e.target.value }))}
                        className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                      >
                        <option value="">请选择课程</option>
                        {courses.map((course) => (
                          <option key={course.id} value={course.id}>{course.name}</option>
                        ))}
                      </select>
                    </label>
                  )}
                </div>
                <Field label="描述" value={datasetForm.description} onChange={(v) => setDatasetForm((f) => ({ ...f, description: v }))} />
                <div className="flex justify-end">
                  <Button onClick={() => void submitDataset()} disabled={actionId !== null || !datasetForm.name.trim()}>
                    创建数据集
                  </Button>
                </div>
              </>
            )}
          </CardContent>
        </Card>
      )}

      {/* 实验模板列表 */}
      {tab === "experiments" && (
        <div className="space-y-3">
          {loading ? (
            <p className="py-8 text-center text-sm text-muted-foreground">加载中...</p>
          ) : experiments.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">暂无实验模板。</p>
          ) : (
            experiments.map((exp) => (
              <Card key={exp.id}>
                <CardContent className="flex items-center gap-4 p-4">
                  <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-green-100 dark:bg-green-950">
                    <FlaskConical className="size-6 text-green-600 dark:text-green-400" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="truncate text-sm font-semibold">{exp.title}</h3>
                      <Badge variant={exp.status === "PUBLISHED" ? "default" : "secondary"} className="text-[10px]">
                        {STATUS_LABELS[exp.status] ?? exp.status}
                      </Badge>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">
                      {TYPE_LABELS[exp.type] ?? exp.type}
                      {exp.imageName ? ` · 镜像 ${exp.imageName}` : ""}
                      {exp.datasetName ? ` · 数据集 ${exp.datasetName}` : ""}
                      {' · '}{exp.cpuMilli}m CPU / {exp.memoryMb}MB / {exp.gpu} GPU
                    </p>
                  </div>
                  <div className="flex shrink-0 gap-1">
                    {exp.status !== "PUBLISHED" && exp.status !== "ARCHIVED" && (
                      <Button variant="ghost" size="icon" className="size-8 text-green-600" title="发布" onClick={() => void changeExperimentStatus(exp, "publish")}>
                        <Upload className="size-4" />
                      </Button>
                    )}
                    {exp.status !== "ARCHIVED" && (
                      <Button variant="ghost" size="icon" className="size-8 text-destructive" title="归档" disabled={actionId !== null} onClick={() => void changeExperimentStatus(exp, "archive")}>
                        <Archive className="size-4" />
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            ))
          )}
        </div>
      )}

      {/* 镜像列表 */}
      {tab === "images" && (
        <div className="space-y-3">
          {loading ? (
            <p className="py-8 text-center text-sm text-muted-foreground">加载中...</p>
          ) : images.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">暂无镜像。</p>
          ) : (
            images.map((image) => (
              <Card key={image.id}>
                <CardContent className="flex items-center gap-4 p-4">
                  <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-blue-100 dark:bg-blue-950">
                    <Box className="size-6 text-blue-600 dark:text-blue-400" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="truncate text-sm font-semibold">{image.name}:{image.tag}</h3>
                      <Badge variant={image.status === "PUBLISHED" ? "default" : "secondary"} className="text-[10px]">
                        {STATUS_LABELS[image.status] ?? image.status}
                      </Badge>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">
                      {image.framework ?? "未标注框架"}
                      {image.dockerRef ? ` · ${image.dockerRef}` : " · 镜像地址待容器环境接入"}
                      {image.description ? ` · ${image.description}` : ""}
                    </p>
                  </div>
                  <div className="flex shrink-0 gap-1">
                    {image.status === "DRAFT" && (
                      <Button variant="ghost" size="icon" className="size-8 text-green-600" title="发布" onClick={() => void changeImageStatus(image, "publish")}>
                        <Upload className="size-4" />
                      </Button>
                    )}
                    {image.status === "PUBLISHED" && (
                      <Button variant="ghost" size="icon" className="size-8 text-destructive" title="废弃" onClick={() => void changeImageStatus(image, "deprecate")}>
                        <Ban className="size-4" />
                      </Button>
                    )}
                  </div>
                </CardContent>
              </Card>
            ))
          )}
        </div>
      )}

      {/* 数据集列表 */}
      {tab === "datasets" && (
        <div className="space-y-3">
          {loading ? (
            <p className="py-8 text-center text-sm text-muted-foreground">加载中...</p>
          ) : datasets.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">暂无数据集。</p>
          ) : (
            datasets.map((dataset) => (
              <Card key={dataset.id}>
                <CardContent className="flex items-center gap-4 p-4">
                  <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-purple-100 dark:bg-purple-950">
                    <Database className="size-6 text-purple-600 dark:text-purple-400" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <h3 className="truncate text-sm font-semibold">{dataset.name}</h3>
                      <Badge variant="outline" className="text-[10px]">v{dataset.version}</Badge>
                      <Badge variant="secondary" className="text-[10px]">
                        {dataset.scope === "PUBLIC" ? "公开" : dataset.scope === "COURSE" ? "课程可见" : dataset.scope === "TEAM" ? "团队可见" : "私有"}
                      </Badge>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">
                      {dataset.description || "暂无描述"} · 文件存储待对象存储接入
                    </p>
                  </div>
                </CardContent>
              </Card>
            ))
          )}
        </div>
      )}
    </div>
  );
}

function Field({
  label,
  value,
  onChange,
  type = "text",
}: {
  label: string;
  value: string;
  onChange: (value: string) => void;
  type?: string;
}) {
  return (
    <label className="space-y-1.5">
      <span className="text-xs font-medium text-muted-foreground">{label}</span>
      <Input type={type} value={value} onChange={(event) => onChange(event.target.value)} />
    </label>
  );
}