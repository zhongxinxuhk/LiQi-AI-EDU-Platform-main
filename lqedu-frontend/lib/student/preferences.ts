"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.student");

/**
 * 学生偏好值：布尔开关或枚举字符串（与后端白名单的类型一一对应）。
 */
export type PreferenceValue = boolean | string;
export type Preferences = Record<string, PreferenceValue>;

type PreferencesPayload = {
  preferences?: unknown;
  notIntegrated?: unknown;
  message?: unknown;
};

export type UseStudentPreferencesResult = {
  preferences: Preferences;
  /** 后端声明的「只记录意愿、通道未接入」能力，供页面渲染「未接入」标注。 */
  notIntegrated: string[];
  loading: boolean;
  saving: boolean;
  error: string | null;
  /** 部分合并写入；成功后用后端返回的全量视图覆盖本地状态。 */
  update: (patch: Preferences) => Promise<void>;
  reload: () => Promise<void>;
};

function readPreferences(value: unknown): Preferences | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    return null;
  }
  const entries = Object.entries(value as Record<string, unknown>).filter(
    (entry): entry is [string, PreferenceValue] =>
      typeof entry[1] === "boolean" || typeof entry[1] === "string",
  );
  return Object.fromEntries(entries);
}

function readNotIntegrated(value: unknown, fallback: string[]): string[] {
  if (!Array.isArray(value)) {
    return fallback;
  }
  return value.filter((item): item is string => typeof item === "string");
}

function readMessage(body: PreferencesPayload | null, fallback: string): string {
  return typeof body?.message === "string" ? body.message : fallback;
}

/**
 * 学生偏好读写 hook。
 *
 * <p>通知 4 页 + 设置页共 5 处消费同一份偏好，且都要处理「加载中 / 保存中 / 失败回滚 / 未接入」
 * 四种状态；集中在此处才能保证各页行为一致，也避免每个页面自己造一份默认值
 * （默认值由后端白名单给出，前端不重复定义）。
 *
 * <p>写入采用<b>乐观更新</b>：先改本地状态让开关立即响应，请求失败再回滚并提示，
 * 避免每点一次开关都要等一个网络往返。并发写入用序号保护，旧响应不会覆盖新状态。
 */
export function useStudentPreferences(): UseStudentPreferencesResult {
  const [preferences, setPreferences] = useState<Preferences>({});
  const [notIntegrated, setNotIntegrated] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // 当前本地状态镜像：乐观更新时同步读写，避免连续点击时读到上一次渲染的旧值
  const localRef = useRef<Preferences>({});
  // 并发写入序号：只有最后一次请求的结果才允许落到状态里
  const requestSeqRef = useRef(0);

  const applyLocal = useCallback((next: Preferences) => {
    localRef.current = next;
    setPreferences(next);
  }, []);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const response = await fetch("/api/student/preferences", { cache: "no-store" });
      const body = (await response.json().catch(() => null)) as PreferencesPayload | null;
      if (!response.ok) {
        throw new Error(readMessage(body, t("preferencesLoadFailed")));
      }
      // 契约保护：后端恒定返回全量偏好键；响应为空说明契约被破坏，
      // 若直接沿用会让所有开关显示为「关闭」，误导用户。
      const parsed = readPreferences(body?.preferences);
      if (!parsed || Object.keys(parsed).length === 0) {
        throw new Error(t("preferencesEmpty"));
      }
      applyLocal(parsed);
      setNotIntegrated((current) => readNotIntegrated(body?.notIntegrated, current));
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : t("preferencesLoadFailed"));
    } finally {
      setLoading(false);
    }
  }, [applyLocal]);

  useEffect(() => {
    // 延迟到下一轮事件循环，避免在 effect 内同步 setState 触发级联渲染
    // （与 student-dashboard-content.tsx 保持一致的写法）。
    const timer = window.setTimeout(() => {
      void load();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const update = useCallback(
    async (patch: Preferences) => {
      const snapshot = localRef.current;
      applyLocal({ ...snapshot, ...patch });

      const seq = ++requestSeqRef.current;
      setSaving(true);
      setError(null);

      try {
        const response = await fetch("/api/student/preferences", {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ preferences: patch }),
        });
        const body = (await response.json().catch(() => null)) as PreferencesPayload | null;
        if (!response.ok) {
          throw new Error(readMessage(body, t("preferencesSaveFailed")));
        }
        if (seq !== requestSeqRef.current) {
          // 已有更新的写入在途，本次响应已过期，丢弃以免覆盖新状态
          return;
        }
        const merged = readPreferences(body?.preferences);
        if (merged) {
          applyLocal(merged);
        }
        setNotIntegrated((current) => readNotIntegrated(body?.notIntegrated, current));
      } catch (caught) {
        if (seq !== requestSeqRef.current) {
          return;
        }
        applyLocal(snapshot);
        setError(caught instanceof Error ? caught.message : t("preferencesSaveFailed"));
      } finally {
        if (seq === requestSeqRef.current) {
          setSaving(false);
        }
      }
    },
    [applyLocal],
  );

  return { preferences, notIntegrated, loading, saving, error, update, reload: load };
}
