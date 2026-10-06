"use client";

import { useEffect, useMemo, useState } from "react";
import { getTranslations } from "@/lib/static-translations";
import { Link } from "@/lib/navigation";
import { cn } from "@/lib/utils";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { listLabs } from "@/lib/labs/api";
import type { LabExperiment, LabStatus, LabType } from "@/lib/labs/types";
import {
  FlaskConical,
  Search,
  Code,
  Cpu,
  Database,
  Clock,
  ArrowRight,
  Layers,
  Loader2,
} from "lucide-react";

const FILTERS: { key: string; value: LabType | "all" }[] = [
  { key: "lab.filter.all", value: "all" },
  { key: "lab.filter.coding", value: "coding" },
  { key: "lab.filter.training", value: "training" },
  { key: "lab.filter.data", value: "data" },
];

const TYPE_ICON: Record<LabType, React.ElementType> = {
  coding: Code,
  training: Cpu,
  data: Database,
};

function EnvironmentIcon({ env }: { env: string }) {
  const t = getTranslations("Student");
  if (env === "VSCode Web" || env === "VS Code Web") return <Code className="size-3.5" />;
  if (env === t("lab.envTerminal")) return <Cpu className="size-3.5" />;
  return <FlaskConical className="size-3.5" />;
}

const STATUS_STYLE: Record<LabStatus, string> = {
  available: "bg-zinc-100 text-zinc-700 dark:bg-zinc-900 dark:text-zinc-300",
  inProgress: "bg-emerald-50 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-300",
  completed: "bg-zinc-100 text-zinc-600 dark:bg-zinc-900 dark:text-zinc-400",
  expired: "bg-red-50 text-red-700 dark:bg-red-950 dark:text-red-300",
};

export default function LabContent() {
  const t = getTranslations("Student");
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState<LabType | "all">("all");
  const [experiments, setExperiments] = useState<LabExperiment[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;
    const timer = window.setTimeout(() => {
      void (async () => {
        setLoading(true);
        setError("");
        try {
          const data = await listLabs({
            type: filter,
            q: search.trim() || undefined,
          });
          if (!cancelled) {
            setExperiments(data);
          }
        } catch (err) {
          if (!cancelled) {
            setExperiments([]);
            setError(err instanceof Error ? err.message : t("lab.loadFailed"));
          }
        } finally {
          if (!cancelled) {
            setLoading(false);
          }
        }
      })();
    }, 200);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [filter, search, t]);

  const emptyHint = useMemo(() => {
    if (loading) return null;
    if (error) return error;
    return t("lab.emptyFiltered");
  }, [error, loading, t]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-2">
        <div className="inline-flex w-fit items-center gap-2 rounded-full border bg-card/70 px-3 py-1 text-xs text-muted-foreground shadow-sm">
          <Layers className="size-3.5 text-primary" />
          {t("lab.heroChips")}
        </div>
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">{t("lab.title")}</h1>
          <p className="mt-1 text-sm text-muted-foreground">{t("lab.subtitle")}</p>
        </div>
      </div>

      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="relative w-full max-w-sm">
          <Search className="absolute left-2.5 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            placeholder={t("lab.searchPlaceholder")}
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className="pl-8"
          />
        </div>
        <div className="flex gap-2">
          {FILTERS.map((f) => (
            <Button
              key={f.value}
              variant={filter === f.value ? "default" : "outline"}
              size="sm"
              onClick={() => setFilter(f.value)}
            >
              {t(f.key)}
            </Button>
          ))}
        </div>
      </div>

      {loading ? (
        <div className="flex items-center justify-center gap-2 py-20 text-sm text-muted-foreground">
          <Loader2 className="size-4 animate-spin" />
          {t("lab.loading")}
        </div>
      ) : experiments.length === 0 ? (
        <div className="flex flex-col items-center justify-center py-20 text-muted-foreground">
          <FlaskConical className="mb-4 size-12 opacity-30" />
          <p className="text-sm">{emptyHint}</p>
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {experiments.map((exp) => {
            const TypeIcon = exp.type ? TYPE_ICON[exp.type] : FlaskConical;
            return (
              <Card key={exp.id} className="card-hover-glow group transition-all hover:-translate-y-0.5 hover:shadow-md">
                <CardHeader className="flex flex-row items-start justify-between gap-2 pb-2">
                  <div className="flex items-center gap-2.5">
                    <div className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10">
                      <TypeIcon className="size-4.5 text-primary" />
                    </div>
                    <CardTitle className="text-sm font-medium leading-snug">
                      {exp.name}
                    </CardTitle>
                  </div>
                  {exp.status ? (
                    <Badge
                      className={cn("shrink-0 text-[11px] font-medium border-0", STATUS_STYLE[exp.status])}
                    >
                      {t(`lab.status.${exp.status}`)}
                    </Badge>
                  ) : (
                    <Badge variant="outline" className="shrink-0 text-[11px]">
                      {t("lab.notIntegrated")}
                    </Badge>
                  )}
                </CardHeader>
                <CardContent className="space-y-3">
                  <p className="line-clamp-2 min-h-10 text-xs leading-relaxed text-muted-foreground">
                    {exp.summary ?? "—"}
                  </p>
                  <div>
                    <div className="mb-1.5 flex items-center justify-between text-[11px] text-muted-foreground">
                      <span>{t("lab.progress")}</span>
                      <span>{exp.progress === null ? t("lab.notIntegrated") : `${exp.progress}%`}</span>
                    </div>
                    <div className="h-1.5 overflow-hidden rounded-full bg-muted">
                      <div
                        className="h-full rounded-full bg-primary transition-all"
                        style={{ width: exp.progress === null ? "0%" : `${exp.progress}%` }}
                      />
                    </div>
                  </div>
                  <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-muted-foreground">
                    <Badge variant="secondary" className="text-[10px]">
                      {exp.type ? t(`lab.filter.${exp.type}`) : t("lab.notIntegrated")}
                    </Badge>
                    <span className="inline-flex items-center gap-1">
                      <EnvironmentIcon env={exp.environment ?? ""} />
                      {exp.environment ?? t("lab.notIntegrated")}
                    </span>
                    <span className="inline-flex items-center gap-1">
                      <Clock className="size-3.5" />
                      {t("lab.deadlineWithTime", { time: exp.deadline ?? t("lab.notIntegrated") })}
                    </span>
                  </div>
                  <div className="pt-1">
                    <Link
                      href={`/student/lab/${exp.id}`}
                      className="inline-flex h-8 w-full items-center justify-center gap-1.5 rounded-lg border border-border bg-background px-2.5 text-sm font-medium hover:bg-muted"
                    >
                      {t("lab.viewDetail")}
                      <ArrowRight className="size-3.5" />
                    </Link>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
