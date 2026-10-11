import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { getTranslations } from "@/lib/static-translations";

/**
 * 头像 BFF 路由契约测试（P2）。
 *
 * <p>覆盖两条链路：① POST /api/auth/avatar —— 会话校验、尺寸 / 魔数校验
 * （声明 MIME 不参与判定）、转发后端的 multipart 形态（字段名 / 嗅探类型 / 头）、
 * 以及带 `v=` 版号的返回地址；② GET /api/auth/avatar/[userId] ——
 * 本人或管理员可读、他人 403、未登录 401、非 UUID 400、后端 404/异常类型映射。
 */

const { getSessionMock } = vi.hoisted(() => ({ getSessionMock: vi.fn() }));

vi.hoisted(() => {
  process.env.BACKEND_API_URL = "http://backend.internal";
  process.env.BACKEND_ADMIN_USERNAME = "bff-admin";
  process.env.BACKEND_ADMIN_PASSWORD = "bff-secret";
});

vi.mock("@/lib/session", () => ({ getSession: getSessionMock }));

import { POST } from "@/app/api/auth/avatar/route";
import { GET } from "@/app/api/auth/avatar/[userId]/route";

const t = getTranslations("Api.auth");
const tc = getTranslations("Api.common");

const USER_ID = "22222222-2222-2222-2222-222222222222";
const OTHER_ID = "33333333-3333-3333-3333-333333333333";
const VERSION_MS = 1759900000000;

const PNG_BYTES = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x01, 0x02]);
const JPEG_BYTES = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 0x00]);

type FetchHandler = (input: unknown, init?: RequestInit) => Response | Promise<Response>;

const fetchMock = vi.fn<FetchHandler>();

function stubSession(role: "student" | "admin" | null, userId = USER_ID) {
  getSessionMock.mockResolvedValue(
    role === null
      ? null
      : {
          userId,
          role,
          roles: [role],
          expiresAt: new Date(Date.now() + 60_000),
          // P0-2 子束 4：业务端点只认会话内嵌 Bearer，桩会话必须带令牌。
          auth: { accessToken: "access-1", refreshToken: "refresh-1", deviceId: "device-1" },
        },
  );
}

function uploadRequest(file: File): Request {
  const form = new FormData();
  form.set("avatar", file);
  return new Request("http://localhost/api/auth/avatar", { method: "POST", body: form });
}

async function jsonOf(response: Response) {
  return await response.json() as Record<string, unknown>;
}

beforeEach(() => {
  fetchMock.mockReset();
  getSessionMock.mockReset();
  vi.stubGlobal("fetch", fetchMock);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("POST /api/auth/avatar（P2 收口）", () => {
  it("未登录：401 且不触达后端", async () => {
    stubSession(null);

    const response = await POST(uploadRequest(new File([PNG_BYTES], "a.png", { type: "image/png" })));

    expect(response.status).toBe(401);
    expect((await jsonOf(response)).message).toBe(tc("unauthorized"));
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("缺少文件字段：400 且不触达后端", async () => {
    stubSession("student");

    const response = await POST(new Request("http://localhost/api/auth/avatar", { method: "POST", body: new FormData() }));

    expect(response.status).toBe(400);
    expect((await jsonOf(response)).message).toBe(t("avatarSelectFile"));
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("请求体超过 3MB：按 Content-Length 直接 400，不解析也不触达后端", async () => {
    stubSession("student");
    const request = new Request("http://localhost/api/auth/avatar", {
      method: "POST",
      headers: { "content-length": String(4 * 1024 * 1024) },
      body: "x",
    });

    const response = await POST(request);

    expect(response.status).toBe(400);
    expect((await jsonOf(response)).message).toBe(t("avatarTooLarge"));
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("文件本体超过 2MB：400 且不触达后端", async () => {
    stubSession("student");
    const oversized = new Uint8Array(2 * 1024 * 1024 + 1);
    oversized.set(PNG_BYTES, 0);

    const response = await POST(uploadRequest(new File([oversized], "big.png", { type: "image/png" })));

    expect(response.status).toBe(400);
    expect((await jsonOf(response)).message).toBe(t("avatarTooLarge"));
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("声明 image/png 但内容是文本：按魔数拒绝 400", async () => {
    stubSession("student");

    const response = await POST(uploadRequest(
      new File([new TextEncoder().encode("not an image")], "fake.png", { type: "image/png" }),
    ));

    expect(response.status).toBe(400);
    expect((await jsonOf(response)).message).toBe(t("avatarTypeUnsupported"));
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("伪扩展名正例：字节是 PNG（声明 text/plain、文件名 .jpg）按嗅探类型转发并返回带版号的 BFF 地址", async () => {
    stubSession("student");
    fetchMock.mockResolvedValue(new Response(
      JSON.stringify({ contentType: "image/png", byteSize: PNG_BYTES.length, updatedAtEpochMillis: VERSION_MS }),
      { status: 200, headers: { "content-type": "application/json" } },
    ));

    const response = await POST(uploadRequest(
      new File([PNG_BYTES], "photo.jpg", { type: "text/plain" }),
    ));

    expect(response.status).toBe(200);
    expect((await jsonOf(response)).avatarUrl).toBe(`/api/auth/avatar/${USER_ID}?v=${VERSION_MS}`);

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(String(url)).toBe(`http://backend.internal/api/admin/iam/users/${USER_ID}/avatar`);
    expect(init?.method).toBe("POST");

    const forwarded = init?.body as FormData;
    const forwardedFile = forwarded.get("avatar") as File;
    expect(forwardedFile.type).toBe("image/png");
    expect(new Uint8Array(await forwardedFile.arrayBuffer())).toEqual(PNG_BYTES);

    const headers = init?.headers as Headers;
    // FormData 请求体不得预置 JSON：Content-Type 由 fetch 生成 multipart 边界。
    expect(headers.get("Content-Type")).toBeNull();
    expect(headers.get("X-LQEDU-Actor-User-Id")).toBeNull();
    expect(headers.get("Authorization")).toBe("Bearer access-1");
  });

  it("后端 4xx：状态码与业务文案透传", async () => {
    stubSession("student");
    fetchMock.mockResolvedValue(new Response(
      JSON.stringify({ message: "头像仅支持 JPG、PNG、WebP 或 GIF。" }),
      { status: 400, headers: { "content-type": "application/json" } },
    ));

    const response = await POST(uploadRequest(new File([JPEG_BYTES], "a.jpg", { type: "image/jpeg" })));

    expect(response.status).toBe(400);
    expect((await jsonOf(response)).message).toBe("头像仅支持 JPG、PNG、WebP 或 GIF。");
  });
});

describe("GET /api/auth/avatar/[userId]（P2 收口）", () => {
  function getRequest(userId: string): [Request, { params: Promise<{ userId: string }> }] {
    return [
      new Request(`http://localhost/api/auth/avatar/${userId}`),
      { params: Promise.resolve({ userId }) },
    ];
  }

  it("未登录：401 且不触达后端", async () => {
    stubSession(null);

    const response = await GET(...getRequest(USER_ID));

    expect(response.status).toBe(401);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("非 UUID：400 且不触达后端", async () => {
    stubSession("student");

    const response = await GET(...getRequest("not-a-uuid"));

    expect(response.status).toBe(400);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("学生读取他人头像：403 且不触达后端", async () => {
    stubSession("student");

    const response = await GET(...getRequest(OTHER_ID));

    expect(response.status).toBe(403);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("本人读取：200 原样返回字节与嗅探类型", async () => {
    stubSession("student");
    fetchMock.mockResolvedValue(new Response(PNG_BYTES, {
      status: 200,
      headers: { "content-type": "image/png", "content-length": String(PNG_BYTES.length) },
    }));

    const response = await GET(...getRequest(USER_ID));

    expect(response.status).toBe(200);
    expect(response.headers.get("Content-Type")).toBe("image/png");
    expect(new Uint8Array(await response.arrayBuffer())).toEqual(PNG_BYTES);
    expect(String(fetchMock.mock.calls[0]?.[0])).toBe(
      `http://backend.internal/api/admin/iam/users/${USER_ID}/avatar`,
    );
  });

  it("管理员读取他人头像：200", async () => {
    stubSession("admin");
    fetchMock.mockResolvedValue(new Response(JPEG_BYTES, {
      status: 200,
      headers: { "content-type": "image/jpeg" },
    }));

    const response = await GET(...getRequest(OTHER_ID));

    expect(response.status).toBe(200);
    expect(response.headers.get("Content-Type")).toBe("image/jpeg");
  });

  it("后端 404：映射为 404 而不是 500", async () => {
    stubSession("student");
    fetchMock.mockResolvedValue(new Response(
      JSON.stringify({ message: "该用户还没有上传头像。" }),
      { status: 404, headers: { "content-type": "application/json" } },
    ));

    const response = await GET(...getRequest(USER_ID));

    expect(response.status).toBe(404);
  });

  it("后端返回白名单外的内容类型：按 502 处理，不把可疑类型以同源身份回给浏览器", async () => {
    stubSession("student");
    fetchMock.mockResolvedValue(new Response("<html>evil</html>", {
      status: 200,
      headers: { "content-type": "text/html" },
    }));

    const response = await GET(...getRequest(USER_ID));

    expect(response.status).toBe(502);
    expect((await jsonOf(response)).message).toBe(tc("internal"));
  });
});
