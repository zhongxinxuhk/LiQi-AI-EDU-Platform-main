"use client";
import { SelectField } from "@/components/ui/form-controls";

import { useCallback, useEffect, useState } from "react";
import {
  ChevronDown,
  ChevronRight,
  FolderOpen,
  FolderPlus,
  FilePlus,
  FileText,
  Presentation,
  FileVideo,
  Database,
  Code2,
  Package,
  Archive,
  X,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { getTranslations, type Translator } from "@/lib/static-translations";

interface ChapterNode {
  id: string;
  title: string;
  description?: string | null;
  resourceCount: number;
  children: ChapterNode[];
}

interface ResourceItem {
  id: string;
  groupId: string;
  title: string;
  type: string;
  fileName?: string | null;
  sizeBytes: number;
  url?: string | null;
  version: number;
  status: string;
}

const TYPE_LABEL_KEYS: Record<string, string> = {
  DOC: "typeLabels.DOC",
  SLIDES: "typeLabels.SLIDES",
  VIDEO: "typeLabels.VIDEO",
  DATASET: "typeLabels.DATASET",
  CODE: "typeLabels.CODE",
  OTHER: "typeLabels.OTHER",
};

const TYPE_ICONS: Record<string, typeof FileText> = {
  DOC: FileText,
  SLIDES: Presentation,
  VIDEO: FileVideo,
  DATASET: Database,
  CODE: Code2,
  OTHER: Package,
};

interface ChapterFormState {
  title: string;
  description: string;
  sortOrder: string;
}

interface ResourceFormState {
  title: string;
  type: string;
  fileName: string;
  sizeBytes: string;
  url: string;
  groupId: string;
}

export default function CurriculumManager({ courseId }: { courseId: string }) {
  const t = getTranslations("Teacher.courses.curriculum");
  const [tree, setTree] = useState<ChapterNode[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [expanded, setExpanded] = useState<Set<string>>(new Set());
  const [resources, setResources] = useState<Record<string, ResourceItem[]>>({});
  const [chapterForm, setChapterForm] = useState<ChapterFormState>({ title: "", description: "", sortOrder: "" });
  const [chapterFormOpen, setChapterFormOpen] = useState(false);
  const [chapterFormParent, setChapterFormParent] = useState<string | null>(null);
  const [resourceFormTarget, setResourceFormTarget] = useState<string | null>(null);
  const [resourceForm, setResourceForm] = useState<ResourceFormState>({
    title: "", type: "DOC", fileName: "", sizeBytes: "", url: "", groupId: "",
  });
  const [actionId, setActionId] = useState<string | null>(null);

  const loadTree = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch(`/api/teacher/courses/${courseId}/curriculum`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("loadFailed"));
      }
      setTree(Array.isArray(body) ? body : []);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("loadFailed"));
    } finally {
      setLoading(false);
    }
  }, [courseId, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadTree();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadTree]);

  async function toggleChapter(chapterId: string) {
    const isOpening = !expanded.has(chapterId);
    setExpanded((current) => {
      const next = new Set(current);
      if (next.has(chapterId)) {
        next.delete(chapterId);
      } else {
        next.add(chapterId);
      }
      return next;
    });
    if (isOpening && !resources[chapterId]) {
      await loadResources(chapterId);
    }
  }

  async function loadResources(chapterId: string) {
    try {
      const response = await fetch(`/api/teacher/chapters/${chapterId}/resources?pageSize=100`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("resourcesLoadFailed"));
      }
      setResources((current) => ({ ...current, [chapterId]: Array.isArray(body.items) ? body.items : [] }));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("resourcesLoadFailed"));
    }
  }

  async function submitChapter() {
    setActionId("chapter");
    setError("");
    setSuccess("");
    try {
      const payload = {
        parentId: chapterFormParent,
        title: chapterForm.title.trim(),
        description: chapterForm.description.trim() || null,
        sortOrder: chapterForm.sortOrder ? Number(chapterForm.sortOrder) : 0,
      };
      const response = await fetch(`/api/teacher/courses/${courseId}/chapters`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("createFailed"));
      }
      setSuccess(t("created"));
      setChapterForm({ title: "", description: "", sortOrder: "" });
      setChapterFormOpen(false);
      setChapterFormParent(null);
      await loadTree();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("createFailed"));
    } finally {
      setActionId(null);
    }
  }

  async function archiveChapter(chapterId: string) {
    setActionId(chapterId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/chapters/${chapterId}/archive`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("archiveChapterFailed"));
      }
      setSuccess(t("chapterArchived"));
      await loadTree();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("archiveChapterFailed"));
    } finally {
      setActionId(null);
    }
  }

  async function submitResource() {
    setActionId("resource");
    setError("");
    setSuccess("");
    try {
      const payload = {
        groupId: resourceForm.groupId.trim() || null,
        title: resourceForm.title.trim(),
        type: resourceForm.type,
        fileName: resourceForm.fileName.trim() || null,
        mimeType: null,
        sizeBytes: resourceForm.sizeBytes ? Number(resourceForm.sizeBytes) : 0,
        url: resourceForm.url.trim() || null,
      };
      const response = await fetch(`/api/teacher/chapters/${resourceFormTarget}/resources`, {
        method: "POST",
        credentials: "include",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("addResourceFailed"));
      }
      setSuccess(t("resourceAdded"));
      setResourceForm({ title: "", type: "DOC", fileName: "", sizeBytes: "", url: "", groupId: "" });
      setResourceFormTarget(null);
      if (resourceFormTarget) {
        await loadResources(resourceFormTarget);
      }
      await loadTree();
    } catch (err) {
      setError(err instanceof Error ? err.message : t("addResourceFailed"));
    } finally {
      setActionId(null);
    }
  }

  async function archiveResource(chapterId: string, resourceId: string) {
    setActionId(resourceId);
    setError("");
    setSuccess("");
    try {
      const response = await fetch(`/api/teacher/resources/${resourceId}/archive`, {
        method: "POST",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("archiveResourceFailed"));
      }
      setSuccess(t("resourceArchived"));
      await Promise.all([loadResources(chapterId), loadTree()]);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("archiveResourceFailed"));
    } finally {
      setActionId(null);
    }
  }

  function openChapterForm(parentId: string | null) {
    setChapterFormParent(parentId);
    setChapterFormOpen(true);
    setChapterForm({ title: "", description: "", sortOrder: "" });
    setError("");
    setSuccess("");
  }

  function openResourceForm(chapterId: string) {
    setResourceFormTarget(chapterId);
    setResourceForm({ title: "", type: "DOC", fileName: "", sizeBytes: "", url: "", groupId: "" });
    setError("");
    setSuccess("");
  }

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between gap-3">
          <p className="text-xs font-medium text-muted-foreground">{t("title")}</p>
        <Button variant="outline" size="sm" className="gap-1" onClick={() => openChapterForm(null)}>
            <FolderPlus className="size-3.5" /> {t("addChapter")}
        </Button>
      </div>

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {success && <p className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{success}</p>}

      {loading ? (
          <p className="py-6 text-center text-sm text-muted-foreground">{t("loading")}</p>
      ) : tree.length === 0 ? (
          <p className="py-6 text-center text-sm text-muted-foreground">{t("empty")}</p>
      ) : (
        <div className="space-y-1">
          {tree.map((node) => (
            <ChapterRow
              key={node.id}
              node={node}
              depth={0}
              expanded={expanded}
              resources={resources}
              actionId={actionId}
              onToggle={toggleChapter}
              onAddChild={openChapterForm}
              onAddResource={openResourceForm}
              onArchiveChapter={archiveChapter}
              onArchiveResource={archiveResource}
                t={t}
              typeIcons={TYPE_ICONS}
            />
          ))}
        </div>
      )}

      {chapterFormOpen && (
        <div className="rounded-lg border bg-muted/30 p-3">
          <div className="mb-2 flex items-center justify-between">
              <p className="text-sm font-medium">{t("addChapterForm")}{chapterFormParent ? t("subChapterSuffix") : ""}</p>
            <button type="button" className="rounded-sm p-0.5 hover:text-destructive" onClick={() => setChapterFormOpen(false)}>
              <X className="size-4" />
            </button>
          </div>
          <div className="grid gap-2 sm:grid-cols-[1fr_1fr_90px_auto]">
            <Input
                placeholder={t("chapterTitlePlaceholder")}
              value={chapterForm.title}
              onChange={(event) => setChapterForm((f) => ({ ...f, title: event.target.value }))}
            />
            <Input
                placeholder={t("chapterDescriptionPlaceholder")}
              value={chapterForm.description}
              onChange={(event) => setChapterForm((f) => ({ ...f, description: event.target.value }))}
            />
            <Input
                placeholder={t("sortOrderPlaceholder")}
              type="number"
              value={chapterForm.sortOrder}
              onChange={(event) => setChapterForm((f) => ({ ...f, sortOrder: event.target.value }))}
            />
            <Button size="sm" onClick={() => void submitChapter()} disabled={actionId !== null || !chapterForm.title.trim()}>
                {t("save")}
            </Button>
          </div>
        </div>
      )}

      {resourceFormTarget && (
        <div className="rounded-lg border bg-muted/30 p-3">
          <div className="mb-2 flex items-center justify-between">
              <p className="text-sm font-medium">{t("addResource")}</p>
            <button type="button" className="rounded-sm p-0.5 hover:text-destructive" onClick={() => setResourceFormTarget(null)}>
              <X className="size-4" />
            </button>
          </div>
          <div className="grid gap-2 sm:grid-cols-4">
            <Input
                placeholder={t("resourceTitlePlaceholder")}
              value={resourceForm.title}
              onChange={(event) => setResourceForm((f) => ({ ...f, title: event.target.value }))}
            />
            <SelectField
              value={resourceForm.type}
              onChange={(event) => setResourceForm((f) => ({ ...f, type: event.target.value }))}
              className="h-9 rounded-lg border border-input bg-background px-3 text-sm"
            >
                {Object.entries(TYPE_LABEL_KEYS).map(([value, key]) => (
                  <option key={value} value={value}>{t(key)}</option>
              ))}
            </SelectField>
            <Input
                placeholder={t("fileNamePlaceholder")}
              value={resourceForm.fileName}
              onChange={(event) => setResourceForm((f) => ({ ...f, fileName: event.target.value }))}
            />
            <Input
                placeholder={t("sizeBytesPlaceholder")}
              type="number"
              value={resourceForm.sizeBytes}
              onChange={(event) => setResourceForm((f) => ({ ...f, sizeBytes: event.target.value }))}
            />
            <Input
                placeholder={t("urlPlaceholder")}
              value={resourceForm.url}
              onChange={(event) => setResourceForm((f) => ({ ...f, url: event.target.value }))}
            />
            <Input
                placeholder={t("groupIdPlaceholder")}
              value={resourceForm.groupId}
              onChange={(event) => setResourceForm((f) => ({ ...f, groupId: event.target.value }))}
            />
            <div className="col-span-2 flex justify-end">
              <Button size="sm" onClick={() => void submitResource()} disabled={actionId !== null}>
                  {t("add")}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function ChapterRow({
  node,
  depth,
  expanded,
  resources,
  actionId,
  onToggle,
  onAddChild,
  onAddResource,
  onArchiveChapter,
  onArchiveResource,
  t,
  typeIcons,
}: {
  node: ChapterNode;
  depth: number;
  expanded: Set<string>;
  resources: Record<string, ResourceItem[]>;
  actionId: string | null;
  onToggle: (id: string) => void;
  onAddChild: (parentId: string) => void;
  onAddResource: (chapterId: string) => void;
  onArchiveChapter: (chapterId: string) => void;
  onArchiveResource: (chapterId: string, resourceId: string) => void;
  t: Translator;
  typeIcons: Record<string, typeof FileText>;
}) {
  const isOpen = expanded.has(node.id);
  const hasChildren = (node.children ?? []).length > 0;
  const chapterResources = resources[node.id] ?? [];
  const hasResources = chapterResources.length > 0;

  return (
    <div className="space-y-1">
      <div className="flex items-center gap-1 rounded-lg border bg-background px-2 py-1.5">
        <span style={{ paddingLeft: `${depth * 20}px` }} />
        <button
          type="button"
          className="flex min-w-0 flex-1 items-center gap-2 py-1 text-left"
          onClick={() => onToggle(node.id)}
        >
          {hasChildren || hasResources ? (
            isOpen ? <ChevronDown className="size-4 shrink-0 text-muted-foreground" /> : <ChevronRight className="size-4 shrink-0 text-muted-foreground" />
          ) : (
            <span className="size-4 shrink-0" />
          )}
          <FolderOpen className="size-4 shrink-0 text-blue-600 dark:text-blue-400" />
          <span className="truncate text-sm font-medium">{node.title}</span>
          {node.resourceCount > 0 && <Badge variant="secondary" className="text-[10px]">{t("resourceCount", { count: node.resourceCount })}</Badge>}
        </button>
        <div className="flex shrink-0 gap-1">
          <Button variant="ghost" size="icon" className="size-7" onClick={() => onAddChild(node.id)} title={t("addChildTitle")}>
            <FolderPlus className="size-3.5" />
          </Button>
          <Button variant="ghost" size="icon" className="size-7" onClick={() => onAddResource(node.id)} title={t("addResourceTitle")}>
            <FilePlus className="size-3.5" />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            className="size-7 text-destructive"
            disabled={actionId !== null}
            onClick={() => onArchiveChapter(node.id)}
            title={t("archiveChapterTitle")}
          >
            <Archive className="size-3.5" />
          </Button>
        </div>
      </div>

      {isOpen && hasResources && (
        <div className="ml-8 space-y-1">
          {chapterResources.map((resource) => {
            const Icon = typeIcons[resource.type] ?? Package;
            return (
              <div key={resource.id} className="flex items-center gap-2 rounded-lg border bg-muted/20 px-2 py-1.5">
                <Icon className="size-3.5 shrink-0 text-muted-foreground" />
                <span className="min-w-0 flex-1 truncate text-xs">{resource.title}</span>
                {resource.version > 1 && <Badge variant="outline" className="text-[10px]">v{resource.version}</Badge>}
                <span className="text-[10px] text-muted-foreground">{TYPE_LABEL_KEYS[resource.type] ? t(TYPE_LABEL_KEYS[resource.type]) : resource.type}</span>
                <Button
                  variant="ghost"
                  size="icon"
                  className="size-6 text-destructive"
                  disabled={actionId !== null}
                  onClick={() => onArchiveResource(node.id, resource.id)}
                  title={t("archiveResourceTitle")}
                >
                  <Archive className="size-3" />
                </Button>
              </div>
            );
          })}
        </div>
      )}

      {isOpen && hasChildren && (
        <div className="ml-8 space-y-1">
          {(node.children ?? []).map((child) => (
            <ChapterRow
              key={child.id}
              node={child}
              depth={depth + 1}
              expanded={expanded}
              resources={resources}
              actionId={actionId}
              onToggle={onToggle}
              onAddChild={onAddChild}
              onAddResource={onAddResource}
              onArchiveChapter={onArchiveChapter}
              onArchiveResource={onArchiveResource}
              t={t}
              typeIcons={typeIcons}
            />
          ))}
        </div>
      )}
    </div>
  );
}
