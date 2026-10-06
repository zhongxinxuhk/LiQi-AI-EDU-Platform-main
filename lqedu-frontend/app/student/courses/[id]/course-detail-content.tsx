"use client";

import { useCallback, useEffect, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import {
  BookOpen,
  ChevronDown,
  ChevronRight,
  FileText,
  FileVideo,
  Presentation,
  Database,
  Code2,
  Package,
  Users,
  FolderOpen,
} from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { BackButton } from "@/components/back-button";
import AssignmentSection from "./assignment-section";
import StudentProgressCard from "./student-progress-card";

interface CourseResourceItem {
  id: string;
  title: string;
  type: string;
  fileName?: string | null;
  mimeType?: string | null;
  sizeBytes: number;
  url?: string | null;
  version: number;
  status: string;
}

interface CourseChapterItem {
  id: string;
  title: string;
  description?: string | null;
  resourceCount: number;
  children: CourseChapterItem[];
  resources: CourseResourceItem[];
}

interface CourseDetail {
  id: string;
  name: string;
  code?: string | null;
  description?: string | null;
  studentCount: number;
  teachers?: { userId: string; name: string }[];
}

const TYPE_STYLES: Record<string, { icon: typeof FileText; labelKey: string }> = {
  DOC: { icon: FileText, labelKey: "courses.resourceType.DOC" },
  SLIDES: { icon: Presentation, labelKey: "courses.resourceType.SLIDES" },
  VIDEO: { icon: FileVideo, labelKey: "courses.resourceType.VIDEO" },
  DATASET: { icon: Database, labelKey: "courses.resourceType.DATASET" },
  CODE: { icon: Code2, labelKey: "courses.resourceType.CODE" },
  OTHER: { icon: Package, labelKey: "courses.resourceType.OTHER" },
};

function formatSize(bytes: number) {
  if (!bytes) return "-";
  const units = ["B", "KB", "MB", "GB"];
  let value = bytes;
  let index = 0;
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024;
    index += 1;
  }
  return `${value.toFixed(value >= 10 || index === 0 ? 0 : 1)} ${units[index]}`;
}

function collectIds(tree: CourseChapterItem[]): string[] {
  const ids: string[] = [];
  for (const node of tree) {
    ids.push(node.id);
    ids.push(...collectIds(node.children ?? []));
  }
  return ids;
}

export default function CourseDetailContent({ courseId }: { courseId: string }) {
  const t = getTranslations("Student");
  const [course, setCourse] = useState<CourseDetail | null>(null);
  const [chapters, setChapters] = useState<CourseChapterItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [expanded, setExpanded] = useState<Set<string>>(new Set());

  const loadDetail = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await fetch(`/api/student/courses/${courseId}`, {
        cache: "no-store",
        credentials: "include",
      });
      const body = await response.json();
      if (!response.ok) {
        throw new Error(body.message ?? t("courses.outlineFailed"));
      }
      setCourse(body.course);
      const tree: CourseChapterItem[] = Array.isArray(body.chapters) ? body.chapters : [];
      setChapters(tree);
      setExpanded(new Set(collectIds(tree)));
    } catch (err) {
      setError(err instanceof Error ? err.message : t("courses.outlineFailed"));
    } finally {
      setLoading(false);
    }
  }, [courseId, t]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadDetail();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadDetail]);

  function toggle(id: string) {
    setExpanded((current) => {
      const next = new Set(current);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  }

  const teacherNames = (course?.teachers ?? []).map((teacher) => teacher.name).join("、");

  return (
    <div className="space-y-6">
      <BackButton size="sm" />

      {error && <p className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

      {loading ? (
        <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
          <BookOpen className="mb-3 size-10 animate-pulse opacity-40" />
            <p className="text-sm">{t("courses.loading")}</p>
        </div>
      ) : (
        <>
          {/* 课程信息 */}
          <Card>
            <CardContent className="space-y-3 p-5">
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <h1 className="text-xl font-bold">{course?.name}</h1>
                  <p className="mt-1 font-mono text-xs text-muted-foreground">{course?.code ?? courseId}</p>
                </div>
                <div className="flex items-center gap-2 text-xs text-muted-foreground">
                  <span className="flex items-center gap-1">
                      <Users className="size-3" /> {t("courses.studentCount", { count: course?.studentCount ?? 0 })}
                  </span>
                  <Badge variant="outline" className="text-[10px]">
                    {t("courses.status.inProgress")}
                  </Badge>
                </div>
              </div>
              <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                <Users className="size-3" />
                {t("courses.teacherWithNames", { names: teacherNames || t("courses.teacherUnassigned") })}
              </p>
              {course?.description && (
                <p className="text-sm text-muted-foreground">{course.description}</p>
              )}
            </CardContent>
          </Card>

          {/* 我的学习进度 */}
          <StudentProgressCard courseId={courseId} />

          {/* 章节与资源 */}
          {chapters.length === 0 ? (
            <div className="flex flex-col items-center justify-center rounded-xl border border-dashed py-16 text-muted-foreground">
              <FolderOpen className="mb-3 size-10 opacity-40" />
              <p className="text-sm">{t("courses.emptyChapters")}</p>
            </div>
          ) : (
            <div className="space-y-2">
              <h2 className="text-sm font-semibold text-muted-foreground">{t("courses.chaptersAndResources")}</h2>
              {chapters.map((chapter) => (
                <ChapterNode
                  key={chapter.id}
                  chapter={chapter}
                  depth={0}
                  expanded={expanded}
                  onToggle={toggle}
                />
              ))}
            </div>
          )}

          {/* 作业与任务 */}
          <AssignmentSection courseId={courseId} />
        </>
      )}
    </div>
  );
}

function ChapterNode({
  chapter,
  depth,
  expanded,
  onToggle,
}: {
  chapter: CourseChapterItem;
  depth: number;
  expanded: Set<string>;
  onToggle: (id: string) => void;
}) {
  const t = getTranslations("Student");
  const hasChildren = (chapter.children ?? []).length > 0;
  const hasResources = (chapter.resources ?? []).length > 0;
  const isOpen = expanded.has(chapter.id);

  return (
    <div className="space-y-1">
      <Card className="overflow-hidden">
        <button
          type="button"
          className="flex w-full items-center gap-2 px-4 py-3 text-left transition-colors hover:bg-accent/50"
          onClick={() => onToggle(chapter.id)}
        >
          <span style={{ paddingLeft: `${depth * 20}px` }} />
          {hasChildren || hasResources ? (
            isOpen ? (
              <ChevronDown className="size-4 shrink-0 text-muted-foreground" />
            ) : (
              <ChevronRight className="size-4 shrink-0 text-muted-foreground" />
            )
          ) : (
            <span className="size-4 shrink-0" />
          )}
          <FolderOpen className="size-4 shrink-0 text-blue-600 dark:text-blue-400" />
          <span className="flex-1 text-sm font-medium">{chapter.title}</span>
          {(chapter.resourceCount ?? 0) > 0 && (
            <Badge variant="secondary" className="text-[10px]">
              {t("courses.resourceCount", { count: chapter.resourceCount })}
            </Badge>
          )}
        </button>

        {isOpen && (hasChildren || hasResources) && (
          <CardContent className="space-y-2 border-t bg-muted/20 p-4">
            {(chapter.resources ?? []).map((resource) => (
              <ResourceRow key={resource.id} resource={resource} />
            ))}
            {(chapter.children ?? []).map((child) => (
              <ChapterNode
                key={child.id}
                chapter={child}
                depth={depth + 1}
                expanded={expanded}
                onToggle={onToggle}
              />
            ))}
          </CardContent>
        )}
      </Card>
    </div>
  );
}

function ResourceRow({ resource }: { resource: CourseResourceItem }) {
  const t = getTranslations("Student");
  const style = TYPE_STYLES[resource.type] ?? TYPE_STYLES.OTHER;
  const Icon = style.icon;
  return (
    <div className="flex items-center gap-3 rounded-lg border bg-background px-3 py-2">
      <Icon className="size-4 shrink-0 text-muted-foreground" />
      <span className="min-w-0 flex-1 truncate text-sm">{resource.title}</span>
      <span className="hidden shrink-0 text-xs text-muted-foreground sm:block">
        {formatSize(resource.sizeBytes)}
      </span>
      {resource.version > 1 && (
        <Badge variant="outline" className="shrink-0 text-[10px]">
          v{resource.version}
        </Badge>
      )}
      <span className="shrink-0 text-xs text-muted-foreground">{t(style.labelKey)}</span>
    </div>
  );
}
