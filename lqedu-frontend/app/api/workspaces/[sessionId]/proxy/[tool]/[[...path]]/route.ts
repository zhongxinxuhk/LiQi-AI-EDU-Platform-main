import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { BffError, bffError, withBff } from "@/lib/bff";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.workspaces");
const tc = getTranslations("Api.common");

import { getSession } from "@/lib/session";

/**
 * 实验工具代理：把当前会话的请求透传给后端工作区代理。
 *
 * <p>⚠️ 本路由刻意<b>保留内层 try/catch</b>：它要把后端的流式响应**原样透传**
 * （状态码、响应体、筛选后的响应头），因此错误契约与普通 JSON 路由不同 ——
 * 上游不可达时按网关语义回 <b>502</b>，而不是通用映射的 503。
 * <b>例外：上游 5xx 不透传</b> —— 按 §七.5「5xx 对前端脱敏」统一收敛为 502 + 通用文案，
 * 避免把容器 / 后端的内部错误体（路径、SQL 片段）回给浏览器；2xx / 4xx 仍原样透传。
 * 外层 `withBff` 负责兜住内层之外的意外（如会话读取失败）。
 *
 * <p>第 6 期加固（P1-10）：① tool 仅允许字母数字与短横线；② 路径段拒绝
 * `.` / `..` / 反斜杠（目录穿越）；③ 透传服务端会话身份 userId，
 * 由后端校验会话归属（前端无法用他人 sessionId 访问）。
 */

const TOOL_PATTERN = /^[a-z0-9-]+$/i;

function sanitizePathSegments(segments: string[]): string[] | null {
  for (const segment of segments) {
    if (segment === "" || segment === "." || segment === ".."
        || segment.includes("/") || segment.includes("\\")) {
      return null;
    }
  }
  return segments;
}

export const GET = withBff(async (
  request: Request,
  { params }: { params: Promise<{ sessionId: string; tool: string; path?: string[] }> }
) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: tc("unauthorized") }, { status: 401 });
  }

  const { sessionId, tool, path = [] } = await params;
  if (!TOOL_PATTERN.test(tool)) {
    throw BffError.badRequest(t("invalidTool"));
  }
  const segments = sanitizePathSegments(path);
  if (!segments) {
    throw BffError.badRequest(t("invalidProxyPath"));
  }

  const suffix = segments.map(encodeURIComponent).join("/");
  const requestUrl = new URL(request.url);
  const query = new URLSearchParams(requestUrl.search);
  // 归属校验所需身份只取自服务端会话；浏览器传入的同名参数会被覆盖。
  query.set("userId", session.userId);
  const targetPath =
    `/api/workspaces/${encodeURIComponent(sessionId)}/proxy/${tool}`
    + `${suffix ? `/${suffix}` : ""}?${query.toString()}`;

  try {
    const response = await backendAdminFetch(targetPath, {
      method: "GET",
      headers: {
        Accept: request.headers.get("accept") ?? "*/*",
      },
    });
    if (response.status >= 500) {
      // §七.5「5xx 对前端脱敏」：工作区代理只对 2xx / 4xx 原样透传（工具自身语义），
      // 上游 5xx 一律收敛为网关 502 + 通用文案，避免内部错误体回给浏览器。
      if (response.body) {
        await response.body.cancel().catch(() => undefined);
      }
      return bffError(new Error("workspace proxy upstream status=" + response.status), t("proxyUnavailable"), 502);
    }
    return new Response(response.body, {
      status: response.status,
      statusText: response.statusText,
      headers: filterProxyHeaders(response.headers),
    });
  } catch (error) {
    return bffError(error, t("proxyUnavailable"), 502);
  }
}, t("proxyUnavailable"));

function filterProxyHeaders(headers: Headers) {
  const nextHeaders = new Headers();
  for (const [key, value] of headers.entries()) {
    const lowerKey = key.toLowerCase();
    if (lowerKey === "content-length" || lowerKey === "transfer-encoding") {
      continue;
    }
    if (lowerKey === "x-frame-options" || lowerKey === "content-security-policy") {
      continue;
    }
    nextHeaders.set(key, value);
  }
  return nextHeaders;
}
