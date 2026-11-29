import { NextResponse } from "next/server";
import { backendAdminFetch } from "@/lib/backend-api";
import { getSession } from "@/lib/session";

export async function GET(
  request: Request,
  { params }: { params: Promise<{ sessionId: string; tool: string; path?: string[] }> }
) {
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
    const message = error instanceof Error ? error.message : "实验工具代理暂不可用。";
    return NextResponse.json({ message }, { status: 502 });
  }
}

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
