"use client";
import { SelectField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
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

const TYPE_LABEL_KEYS: Record<string, string> = {
  CODING: "typeLabels.CODING",
  TRAINING: "typeLabels.TRAINING",
  DATA: "typeLabels.DATA",
  AI: "typeLabels.AI",
};

const STATUS_LABEL_KEYS: Record<string, string> = {
  DRAFT: "statusLabels.DRAFT",
  PUBLISHED: "statusLabels.PUBLISHED",
  ARCHIVED: "statusLabels.ARCHIVED",
  DEPRECATED: "statusLabels.DEPRECATED",
};

const SCOPE_LABEL_KEYS: Record<string, string> = {
  PUBLIC: "scopeLabels.PUBLIC",
  COURSE: "scopeLabels.COURSE",
  TEAM: "scopeLabels.TEAM",
  PRIVATE: "scopeLabels.PRIVATE",
};

export default function ExperimentsContent() {
  const t = getTranslations("Teacher.experiments");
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
        throw new Error((expBody.message ?? coursesBody.message ?? t("loadFailed")));
      }
      setCourses(Array.isArray(coursesBody) ? coursesBody : []);
      setExperiments(Array.isArray(expBody.items) ? expBody.items : []);
      setImages(Array.isArray(imagesBody) ? imagesBody : []);
      setDatasets(Array.isArray(datasetsBody) ? datasetsBody : []);
      if (!expForm.courseId && Array.isArray(coursesBody) && coursesBody.length > 0) {
        setExpForm((f) => ({ ...f, courseId: coursesBody[0].id }));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [t]);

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
        throw new Error(body.message ?? t("createExpFailed"));
      }
      setSuccess(t("expCreated"));
      setFormOpen(false);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("createExpFailed"));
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
        throw new Error(body.message ?? t("createImageFailed"));
      }
      setSuccess(t("imageCreated"));
      setFormOpen(false);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("createImageFailed"));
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
        throw new Error(body.message ?? t("createDatasetFailed"));
      }
      setSuccess(t("datasetCreated"));
      setFormOpen(false);
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("createDatasetFailed"));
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
        throw new Error(body.message ?? t("updateExpFailed"));
      }
      setSuccess(action === "publish" ? t("expPublished") : t("expArchived"));
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("updateExpFailed"));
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
        throw new Error(body.message ?? t("updateImageFailed"));
      }
      setSuccess(action === "publish" ? t("imagePublished") : t("imageDeprecated"));
      await loadAll();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("updateImageFailed"));
    } finally {
      setActionId(null);
    }
  }

  const tabs: { key: TabKey; label: string; icon: typeof FlaskConical }[] = [
    { key: "experiments", label: t("tabLabels.experiments"), icon: FlaskConical },
    { key: "images", label: t("tabLabels.images"), icon: Box },
    { key: "datasets", label: t("tabLabels.datasets"), icon: Database },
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
          {tab === "experiments" ? t("createExperiment") : tab === "images" ? t("createLabels.image") : t("createLabels.dataset")}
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
                {tab === "experiments" ? t("formTitles.experiments") : tab === "images" ? t("formTitles.images") : t("formTitles.datasets")}
              </h2>
              <Button variant="ghost" size="sm" onClick={() => setFormOpen(false)}>{t("close")}</Button>
            </div>

            {tab === "experiments" && (
              <>
                <div className="grid gap-3 md:grid-cols-3">
                <Field label={t("expTitleLabel")} value={expForm.title} onChange={(v) => setExpForm((f) => ({ ...f, title: v }))} />
                  <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">{t("expTypeLabel")}</span>
                    <SelectField
                      value={expForm.type}
                      onChange={(e) => setExpForm((f) => ({ ...f, type: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                    {Object.entries(TYPE_LABEL_KEYS).map(([value, key]) => (
                      <option key={value} value={value}>{t(key)}</option>
                      ))}
                    </SelectField>
                  </label>
                  <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">{t("expCourseLabel")}</span>
                    <SelectField
                      value={expForm.courseId}
                      onChange={(e) => setExpForm((f) => ({ ...f, courseId: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                    <option value="">{t("selectCourse")}</option>
                      {courses.map((course) => (
                        <option key={course.id} value={course.id}>{course.name}</option>
                      ))}
                    </SelectField>
                  </label>
                  <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">{t("imageLabel")}</span>
                    <SelectField
                      value={expForm.imageId}
                      onChange={(e) => setExpForm((f) => ({ ...f, imageId: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                    <option value="">{t("noImageOption")}</option>
                      {images.map((image) => (
                        <option key={image.id} value={image.id}>{image.name}:{image.tag}</option>
                      ))}
                    </SelectField>
                  </label>
                  <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">{t("datasetLabel")}</span>
                    <SelectField
                      value={expForm.datasetId}
                      onChange={(e) => setExpForm((f) => ({ ...f, datasetId: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                    <option value="">{t("noDatasetOption")}</option>
                      {datasets.map((dataset) => (
                        <option key={dataset.id} value={dataset.id}>{dataset.name}</option>
                      ))}
                    </SelectField>
                  </label>
                <Field label={t("cpuLabel")} type="number" value={expForm.cpuMilli} onChange={(v) => setExpForm((f) => ({ ...f, cpuMilli: v }))} />
                <Field label={t("memoryLabel")} type="number" value={expForm.memoryMb} onChange={(v) => setExpForm((f) => ({ ...f, memoryMb: v }))} />
                <Field label={t("gpuLabel")} type="number" value={expForm.gpu} onChange={(v) => setExpForm((f) => ({ ...f, gpu: v }))} />
                </div>
              <Field label={t("instructionsLabel")} value={expForm.instructions} onChange={(v) => setExpForm((f) => ({ ...f, instructions: v }))} />
                <div className="flex justify-end">
                  <Button onClick={() => void submitExperiment()} disabled={actionId !== null || !expForm.title.trim() || !expForm.courseId}>
                    {t("createExp")}
                  </Button>
                </div>
              </>
            )}

            {tab === "images" && (
              <>
                <div className="grid gap-3 md:grid-cols-2">
                <Field label={t("imageNameLabel")} value={imageForm.name} onChange={(v) => setImageForm((f) => ({ ...f, name: v }))} />
                <Field label={t("imageTagLabel")} value={imageForm.tag} onChange={(v) => setImageForm((f) => ({ ...f, tag: v }))} />
                <Field label={t("imageFrameworkLabel")} value={imageForm.framework} onChange={(v) => setImageForm((f) => ({ ...f, framework: v }))} />
                <Field label={t("imageRefLabel")} value={imageForm.dockerRef} onChange={(v) => setImageForm((f) => ({ ...f, dockerRef: v }))} />
                </div>
              <Field label={t("descriptionLabel")} value={imageForm.description} onChange={(v) => setImageForm((f) => ({ ...f, description: v }))} />
                <div className="flex justify-end">
                  <Button onClick={() => void submitImage()} disabled={actionId !== null || !imageForm.name.trim()}>
                    {t("createImage")}
                  </Button>
                </div>
              </>
            )}

            {tab === "datasets" && (
              <>
                <div className="grid gap-3 md:grid-cols-3">
                <Field label={t("datasetNameLabel")} value={datasetForm.name} onChange={(v) => setDatasetForm((f) => ({ ...f, name: v }))} />
                  <label className="space-y-1.5">
                  <span className="text-xs font-medium text-muted-foreground">{t("scopeLabel")}</span>
                    <SelectField
                      value={datasetForm.scope}
                      onChange={(e) => setDatasetForm((f) => ({ ...f, scope: e.target.value }))}
                      className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                    >
                    <option value="PUBLIC">{t("scopeLabels.PUBLIC")}</option>
                    <option value="COURSE">{t("scopeLabels.COURSE")}</option>
                    <option value="TEAM">{t("scopeLabels.TEAM")}</option>
                    <option value="PRIVATE">{t("scopeLabels.PRIVATE")}</option>
                    </SelectField>
                  </label>
                  {datasetForm.scope === "COURSE" && (
                    <label className="space-y-1.5">
                      <span className="text-xs font-medium text-muted-foreground">{t("courseLabel")}</span>
                      <SelectField
                        value={datasetForm.courseId}
                        onChange={(e) => setDatasetForm((f) => ({ ...f, courseId: e.target.value }))}
                        className="h-9 w-full rounded-lg border border-input bg-background px-3 text-sm"
                      >
                        <option value="">{t("selectCourse")}</option>
                        {courses.map((course) => (
                          <option key={course.id} value={course.id}>{course.name}</option>
                        ))}
                      </SelectField>
                    </label>
                  )}
                </div>
              <Field label={t("descriptionLabel")} value={datasetForm.description} onChange={(v) => setDatasetForm((f) => ({ ...f, description: v }))} />
                <div className="flex justify-end">
                  <Button onClick={() => void submitDataset()} disabled={actionId !== null || !datasetForm.name.trim()}>
                    {t("createDataset")}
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
            <p className="py-8 text-center text-sm text-muted-foreground">{t("loading")}</p>
          ) : experiments.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">{t("emptyExperiments")}</p>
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
                        {STATUS_LABEL_KEYS[exp.status] ? t(STATUS_LABEL_KEYS[exp.status]) : exp.status}
                      </Badge>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">
                      {TYPE_LABEL_KEYS[exp.type] ? t(TYPE_LABEL_KEYS[exp.type]) : exp.type}
                      {exp.imageName ? ` · ${t("boundImage", { name: exp.imageName })}` : ""}
                      {exp.datasetName ? ` · ${t("boundDataset", { name: exp.datasetName })}` : ""}
                      {' · '}{exp.cpuMilli}m CPU / {exp.memoryMb}MB / {exp.gpu} GPU
                    </p>
                  </div>
                  <div className="flex shrink-0 gap-1">
                    {exp.status !== "PUBLISHED" && exp.status !== "ARCHIVED" && (
                      <Button variant="ghost" size="icon" className="size-8 text-green-600" title={t("publish")} onClick={() => void changeExperimentStatus(exp, "publish")}>
                        <Upload className="size-4" />
                      </Button>
                    )}
                    {exp.status !== "ARCHIVED" && (
                      <Button variant="ghost" size="icon" className="size-8 text-destructive" title={t("archive")} disabled={actionId !== null} onClick={() => void changeExperimentStatus(exp, "archive")}>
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
            <p className="py-8 text-center text-sm text-muted-foreground">{t("loading")}</p>
          ) : images.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">{t("emptyImages")}</p>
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
                        {STATUS_LABEL_KEYS[image.status] ? t(STATUS_LABEL_KEYS[image.status]) : image.status}
                      </Badge>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">
                      {image.framework ?? t("noFramework")}
                      {image.dockerRef ? ` · ${image.dockerRef}` : ` · ${t("refPending")}`}
                      {image.description ? ` · ${image.description}` : ""}
                    </p>
                  </div>
                  <div className="flex shrink-0 gap-1">
                    {image.status === "DRAFT" && (
                      <Button variant="ghost" size="icon" className="size-8 text-green-600" title={t("publish")} onClick={() => void changeImageStatus(image, "publish")}>
                        <Upload className="size-4" />
                      </Button>
                    )}
                    {image.status === "PUBLISHED" && (
                      <Button variant="ghost" size="icon" className="size-8 text-destructive" title={t("deprecate")} onClick={() => void changeImageStatus(image, "deprecate")}>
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
            <p className="py-8 text-center text-sm text-muted-foreground">{t("loading")}</p>
          ) : datasets.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">{t("emptyDatasets")}</p>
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
                        {SCOPE_LABEL_KEYS[dataset.scope] ? t(SCOPE_LABEL_KEYS[dataset.scope]) : t("privateScope")}
                      </Badge>
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted-foreground">
                      {dataset.description || t("noDescription")} · {t("fileStoragePending")}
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
