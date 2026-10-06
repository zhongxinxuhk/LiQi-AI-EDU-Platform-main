import { NextResponse } from "next/server";
import { withBff } from "@/lib/bff";
import { SESSION_COOKIE_NAME } from "@/lib/auth/session-token";
import { getTranslations } from "@/lib/static-translations";

const t = getTranslations("Api.auth");

/**
 * 「会话还在，但后端说这个用户不存在」的出口。
 *
 * <p><b>为什么必须有这么一个路由处理器</b>：Next 只允许在 Server Action / Route Handler
 * 里写 cookie。页面与布局的 <b>RSC 渲染期</b>调用 `deleteSession()`（内部是
 * `cookies().delete()`）会直接抛：
 * <pre>Error: Cookies can only be modified in a Server Action or Route Handler.</pre>
 * 结果整页 500 —— 2026-10-05 实测复现（服务端 digest 970001185）。
 *
 * <p>所以改为：服务端组件 `redirect()` 到这里 —— 一个<b>合法的 cookie 写入点</b> ——
 * 由它清掉会话后再跳登录页。注意这条清理路径此前因为 404 判定写错
 * （拿没有句末全角句号的 `"用户不存在"` 去比对后端的 `"用户不存在。"`）而
 * <b>从未被执行过</b>，上面那个缺陷因此一直没暴露出来。
 *
 * <p>用 GET 是刻意的：它只能由服务端 `redirect()` 触发，语义是「清理一个<b>已经失效</b>
 * 的会话」，与用户主动登出（`POST /api/auth/logout`）不是一回事。
 * 本路由<b>不接受任何目的地参数</b>，免得被人当成开放重定向的跳板。
 */
export const GET = withBff(async (request: Request) => {
  // 删除与跳转放在**同一个响应**上完成：不依赖可变 cookie 存储、少一次往返，
  // 也不会出现「已经跳走了但 cookie 还在」的中间态。
  const response = NextResponse.redirect(new URL("/login", request.url));

  response.cookies.delete(SESSION_COOKIE_NAME);
  // 顺带清掉 OAuth 中转态，与 /api/auth/logout 保持一致，避免残留。
  response.cookies.delete("feishu_oauth_state");
  response.cookies.delete("today_campus_oauth_state");

  return response;
}, t("sessionCleanupFailed"));
