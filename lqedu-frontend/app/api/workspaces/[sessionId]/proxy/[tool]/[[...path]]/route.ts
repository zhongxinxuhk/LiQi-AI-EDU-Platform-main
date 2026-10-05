import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { bffError, withBff } from "@/lib/bff";
import { getSession } from "@/lib/session";

/**
 * 实验工具代理：把当前会话的请求透传给后端工作区代理。
 *
 * <p>⚠️ 本路由刻意<b>保留内层 try/catch</b>：它要把后端的流式响应**原样透传**
 * （状态码、响应体、筛选后的响应头），因此错误契约与普通 JSON 路由不同 ——
 * 上游不可达时按网关语义回 <b>502</b>，而不是通用映射的 503。
 * 外层 `withBff` 负责兜住内层之外的意外（如会话读取失败）。
 */
export const GET = withBff(async (
  request: Request,
  { params }: { params: Promise<{ sessionId: string; tool: string; path?: string[] }> }
) => {
  const session = await getSession();
  if (!session) {
    return NextResponse.json({ message: "未登录。" }, { status: 401 });
  }

  const { sessionId, tool, path = [] } = await params;
  const suffix = path.map(encodeURIComponent).join("/");
  const targetPath = `/api/workspaces/${encodeURIComponent(sessionId)}/proxy/${encodeURIComponent(tool)}${suffix ? `/${suffix}` : ""}`;
  const requestUrl = new URL(request.url);
  const query = requestUrl.search;

  try {
    const response = await backendAdminFetch(`${targetPath}${query}`, {
      method: "GET",
      headers: {
        Accept: request.headers.get("accept") ?? "*/*",
      },
    });
    return new Response(response.body, {
      status: response.status,
      statusText: response.statusText,
      headers: filterProxyHeaders(response.headers),
    });
  } catch (error) {
    return bffError(error, "实验工具代理暂不可用。", 502);
  }
}, "实验工具代理暂不可用。");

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
