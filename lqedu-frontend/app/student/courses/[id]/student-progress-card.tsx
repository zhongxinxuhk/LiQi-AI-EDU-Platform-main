"use client";

import { useCallback, useEffect, useState } from "react";
import { CheckCircle2, ClipboardList, Award } from "lucide-react";
import { getTranslations } from "@/lib/static-translations";
import { Card, CardContent } from "@/components/ui/card";

interface AnalyticsData {
  courseName: string;
  totalAssignments: number;
  submittedCount: number;
  averageScore: number | string | null;
}

export default function StudentProgressCard({ courseId }: { courseId: string }) {
  const t = getTranslations("Student.courses");
  const [data, setData] = useState<AnalyticsData | null>(null);

  const load = useCallback(async () => {
    try {
      const response = await fetch(`/api/student/courses/${courseId}/analytics`, {
        cache: "no-store",
        credentials: "include",
      });
      if (response.ok) {
        setData(await response.json());
      }
    } catch {
      /* 进度加载失败不阻塞页面 */
    }
  }, [courseId]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  if (!data || data.totalAssignments === 0) {
    return null;
  }

  const percent = Math.round((data.submittedCount / data.totalAssignments) * 100);

  return (
    <Card>
      <CardContent className="space-y-3 p-5">
        <h2 className="text-sm font-semibold text-muted-foreground">{t("progressTitle")}</h2>
        <div className="flex flex-wrap items-center gap-6">
          <span className="flex items-center gap-2 text-sm">
            <ClipboardList className="size-4 text-blue-600" />
            {t("progressSubmitted", { submitted: data.submittedCount, total: data.totalAssignments })}
          </span>
          {data.averageScore != null && (
            <span className="flex items-center gap-2 text-sm">
              <Award className="size-4 text-green-600" />
              {t("progressAverage", { score: data.averageScore })}
            </span>
          )}
          <span className="flex items-center gap-2 text-sm">
            <CheckCircle2 className="size-4 text-purple-600" />
            {t("progressCompletion", { percent })}
          </span>
        </div>
        <div className="h-2 w-full overflow-hidden rounded-full bg-muted">
          <div
            className="h-full rounded-full bg-blue-600 transition-all"
            style={{ width: `${percent}%` }}
          />
        </div>
      </CardContent>
    </Card>
  );
}
