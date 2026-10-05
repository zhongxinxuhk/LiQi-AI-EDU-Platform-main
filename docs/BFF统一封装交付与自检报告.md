# BFF 统一封装（`withBff`）交付与自检报告

> 对应方案：`docs/硬编码数据全量替换方案.md` §六.5（已于本束落地）
> 提交：代码 `004c32c` · 文档 `6855b68`
> 日期：2026-10-05
> 本束性质：**计划外的地基性重构**（用户在「下一束待办」三选一中选定 A 项）

---

## 0. 本束定位与门禁执行

本束**不加任何业务功能、不动任何 UI**，只处理一个横切缺陷：

> BFF 路由用**错误文案**反推 HTTP 状态码 ——
> `message.includes("管理员") → 403`、`includes("未登录") → 401`、`includes("教师") → 403`；
> 另有 `error.message`（可能是 Node 原始错误）原样透传给浏览器。
> **改一个字的文案就会改掉状态码**，且是后续每一期都要踩的地基。

| 门禁 | 命令 | 结果 |
|---|---|---|
| 1. 后端单测 | `mvn -B -Dmaven.repo.local=C:/Users/35312/.m2/repository test` | **未执行** —— 本束**未改后端任何文件**，无需重跑（见 §4-S3-1） |
| 2. 类型检查 | `npx tsc --noEmit` | ✅ 0 错误（提交前后各跑一次） |
| 3. 静态检查 | `npx eslint app/api lib next.config.ts` | ✅ 0 错误（1 条既有 warning：`'LabExperiment' is defined but never used`，位于**未改动**的 `lib/labs/types.ts`） |
| 4. 生产构建 | `CODEBUDDY_SAFE_DELETE_ENABLED=0 npm run build` | ✅ `✓ Compiled successfully in 11.0s` / `✓ Generating static pages (119/119)` |
| 5. 真实环境接口实测 | 见 §3.2 | ✅ 冒烟 **9/9 PASS** + 追加 2 例 |

---

## 1. 交付清单

### 1.1 新增

| 文件 | 作用 |
|---|---|
| `lqedu-frontend/lib/bff.ts` | **唯一的错误→状态码判据**：`BffError`、`normalizeError()`、`withBff()`、`bffError()`、`bffMessage()`、`requireRole()`、`ensureNoStore()` |

### 1.2 修改（共 114 个文件）

| 文件 | 改动 |
|---|---|
| `lib/backend-api.ts` | 新增 `BackendResponseError`（携带后端原始状态码）；`readBackendJson` 由 `throw new Error(message)` 改为 `throw new BackendResponseError(response.status, message)`；订正 `requireAdminCredential` 的过时注释 |
| `lib/auth/admin-guard.ts` | `requireAdminSession()` 由「抛普通 `Error("需要管理员权限。")`」改为 `requireRole("admin")`（返回类型化 `SessionPayload`） |
| `next.config.ts` | 新增 `headers()`，对 `/api/:path*` 统一补 `Cache-Control: no-store` |
| `app/api/**/route.ts` × **111 个文件** | 全部 handler 收口为 `export const X = withBff(async (...) => {...}, "<中文 fallback>")`。其中 **103 个文件由 codemod 机械改写**（净减 565 行样板），**6 个手工迁移**（`auth/challenge`、`auth/logout`、`labs`、`labs/[id]`、`workspaces/.../stop`、`workspaces/.../proxy/...`） |

### 1.3 刻意**不**改（两处例外，已在代码注释写明理由）

| 文件 | 原因 |
|---|---|
| `app/api/auth/oauth/[provider]/route.ts` | 其错误契约是 **`302 → /login?error=`** 而非 JSON，套不了 `withBff`；已改为 `bffMessage(err, fallback)`，**仍复用同一套分类判据**，只是不构造 JSON 响应 |
| `app/api/workspaces/[sessionId]/proxy/[tool]/[[...path]]/route.ts` | 需**流式透传**响应体，且须保持**网关语义 502**；已包 `withBff` 但保留内层 `try/catch`，用 `bffError(error, "实验工具代理暂不可用。", 502)` |

### 1.4 收口结果（改造前后对照）

| 指标 | 改造前 | 改造后 |
|---|---|---|
| `message.includes("管理员")` | **47** | **0** |
| `message.includes("未登录")` | 1 | **0** |
| `message.includes("教师")` | 2 | **1**（`oauth` 里对 `displayLabel` 的**业务判断**，非错误嗅探，故意保留） |
| `error.message` 直传（`app/api` 内） | **134** | **0** |
| 未套 `withBff` 的 handler 导出 | 139 | **1**（仅 OAuth 的 `GET`） |
| `withBff` 覆盖的 handler | 0 | **139** |

---

## 2. 设计与关键决策（为什么这样做）

### 2.1 用「错误类型」取代「文案嗅探」

```
 threw ──► normalizeError(error, fallback) ──► BffError{status, code} ──► HTTP
              │
              ├─ error instanceof BffError              → 原样使用（业务显式声明）
              ├─ error instanceof BackendResponseError  → 后端 4xx 原样透传 / 其余归 502
              ├─ error instanceof BackendUnavailableError → 503
              ├─ error instanceof SyntaxError           → 400「请求体格式不正确。」
              └─ 其它                                    → 500（记服务端日志）
```

**判定顺序即优先级**，且是全站**唯一**的状态码判据。

### 2.2 方向性 import（避免模块环）

`lib/bff.ts` 需要 `BackendUnavailableError`；若传输层反过来 import `BffError` 就会成环。
**解法**：传输层自己定义 `BackendResponseError`（只携带后端原始状态），
`lib/bff.ts` **单向** import 传输层。反向 import 会立刻形成循环依赖 —— **勿改**。

### 2.3 `withBff` 不改写 handler 形参（关键）

```ts
export function withBff<TArgs extends unknown[]>(
  handler: (request: Request, ...args: TArgs) => Promise<Response> | Response,
  fallback = "...",
): (request: Request, ...args: TArgs) => Promise<Response>
```

只在**外层包壳**，参数**原样透传**。这样：
- `request` / `params` 的用法与改造前**逐字节一致**，codemod 无需改任何调用点；
- **不会引入新的未使用形参**（否则 `@typescript-eslint/no-unused-vars` 的 `args: "after-used"`
  会在 30+ 个路由上报错）；
- 多行形参（`app/api/.../[id]/route.ts` 那种 `{ params }: { params: Promise<{id: string}> }`）
  与 `_request` 未使用参数的前缀约定都自然保留。

### 2.4 `statusOverride` 只在「错误本身没有可信状态码」时生效

```ts
const status = statusOverride !== undefined && !hasExplicitStatus(error)
  ? statusOverride
  : normalized.status;
```

`hasExplicitStatus()` = `error instanceof BffError || error instanceof BackendResponseError`。
**只为此一处存在**：工作区代理要把「后端连不上」也表达成 502（网关语义），
但又绝不能覆盖掉真实的 `BffError` / 4xx 透传状态。

### 2.5 只对 `INTERNAL` 记日志

传输层已经会记录后端失败（状态码 + URL，**不记 body**），`bffError` 若再记一遍会重复。
故 `bffError` **只在 `code === "INTERNAL"` 时** `console.error`。

### 2.6 试点先行（避开一个真陷阱）

`tsc --noEmit` **单独不足以**验证 `export const GET = withBff(...)` 能否被 Next 的路由类型校验接受
—— `.next/types` 直到 `next build` 才生成。故流程为：
**只改 1 条路由（`teacher/dashboard`）→ `tsc` → 真 `next build` → 才批量改**。试点构建通过后才动其余 110 个文件。

---

## 3. 验收证据

### 3.1 四道构建门禁

```
$ npx tsc --noEmit                      → 0 错误
$ npx eslint app/api lib next.config.ts → 0 错误（1 条既有 warning，在未改动文件里）
$ CODEBUDDY_SAFE_DELETE_ENABLED=0 npm run build
  ✓ Compiled successfully in 11.0s
  ✓ Generating static pages (119/119)
```

### 3.2 真实 HTTP 冒烟（生产构建 + 可控假后端）

**环境**：假后端 `127.0.0.1:8082`（按路径返回 200 / 400 / 500）
+ `SESSION_SECRET=<强值> BACKEND_API_PUBLIC_URL=http://127.0.0.1:8082 node_modules/next/dist/bin/next start -p 3100`
+ 用 `mint-session.js` 以同一密钥自签 admin / student 令牌。

**脚本**：`D:/lqedu-test/bff-smoke/smoke.sh`（仓库外，未提交）+ `fake-backend.mjs`。

| # | 用例 | 期望 | 实得 |
|---|---|---|---|
| 1 | 无会话打 admin 接口 | 401 | ✅ 401 `{"message":"未登录。"}` |
| 2 | 学生打 admin 接口 | 403 | ✅ 403 `{"message":"需要管理员权限。"}` |
| 3 | 学生打 teacher 接口 | 403 | ✅ 403 `{"message":"需要教师权限。"}` |
| 4 | 管理员打 admin 接口 | 200 | ✅ 200（真实载荷透传） |
| 5 | 后端 4xx 业务错误 | 400 原样透传 | ✅ 400 `{"message":"业务校验失败：用户名已存在。"}` |
| 6 | 后端 5xx | 502 且**脱敏** | ✅ 502 `{"message":"后端服务处理请求时出错，请稍后重试。"}` |
| 7 | 无会话打工作区代理 | 401 | ✅ 401 |
| 8 | 响应体不得含内部细节 | 无泄漏 | ✅ 无 `PSQLException`/`edu_class`/`Repository.java`/`fetch failed` |
| 9 | 所有响应带 `Cache-Control` | `no-store` | ✅ 每条均为 `Cache-Control: no-store` |
| 追加 A | 后端**不可达**（杀假后端） | 503 + 归一化中文 | ✅ 503 `{"message":"后端服务暂时不可用，请稍后重试。"}`，无 `fetch failed` |
| 追加 B | 非法 JSON 请求体 | 400 | ✅ 400 `{"message":"请求体格式不正确。"}` |

**佐证**：假后端日志记录了 `summary`×4 / `academic/classes`×4 / `iam/users`×2 次真实请求
→ 证明 `BACKEND_API_PUBLIC_URL` 覆写生效，走的是**真实 HTTP**，而非（`.env.local` 里那个远端域名带来的）超时路径。

**服务端日志（应保留的部分）**：
```
Backend API request failed { url, status: 500, statusText: 'Internal Server Error', contentType }
Backend transport failure { url, detail: 'TypeError: fetch failed' }
```
状态码级信息与 Node 原始错误**只进服务端日志**，浏览器侧拿到的是归一化中文 —— 正是设计意图。

### 3.3 行为变更的依赖面排查（安全依据）

改造引入三处状态码变更，逐条论证**无前端依赖**：

| 变更 | 依据 |
|---|---|
| 未预期进程内错误 `400 → 500` | 全仓 `grep` 无任何代码按 `400` 分支 |
| 后端 5xx 时 BFF `400 → 502` | 同上 |
| 无会话访问需鉴权路由 `403 → 401` | ① 无代码按 `401/403` 分支；② `proxy.ts` 的 matcher 为 `"/((?!api\|trpc\|tools\|_next\|_vercel\|.*\\..*).*)"` —— **`api` 被明确排除**，故 BFF 的 401 **不可能**被中间件转成重定向；页面级保护仍为 307 → `/login` |

全仓唯一按状态码分支的地方是 `lib/auth/secure-login.ts:150` 判 `409`，未受影响。

---

## 4. 自检不足（如实列出，分级）

### S1 —— 应当修补，建议排进下一束

1. **`withBff` 的签名比方案设想弱，角色校验仍靠「每个 handler 自己记得写」。**
   方案 §六.5 原设计是 `withBff(handler, { role, method, timeoutMs, retry })`，把角色校验收进封装。
   实际落地的只有 `withBff(handler, fallback)`：**139 个 handler 里只有 48 处显式做了角色/会话判定**，
   其余靠 `getSession()`（75 处调用点）或本就是公开路由。
   **风险不变**：新写一条路由若忘记 `requireRole()`，仍会放行 —— 这与改造前**相同，未改善**。
   真正想根治，需要「按目录/路径前缀强制角色」的机制（如 `app/api/admin/**` 一律拒绝非 admin）。
2. **超时与重试没有集中在 `withBff`。** `AbortSignal.timeout(10_000)` 在传输层，
   只覆盖「BFF → 后端」这一跳；**BFF 自身的处理耗时没有上限**。方案原意的 `timeoutMs` / `retry` 未实现。
3. **前端无测试基建，`normalizeError()` 没有单测。** 它是纯函数，判定顺序、`statusOverride` 优先级、
   `SyntaxError` 分支都极易单测，但 `lqedu-frontend/package.json` **既无 test 脚本也无 jest/vitest 依赖**。
   当前只有 §3.2 的真实 HTTP 冒烟（11 例）。**建议**：下次要动 `lib/bff.ts` 之前，先补一个最小 vitest 配置。

### S2 —— 已知折衷，可接受但要知道

4. **140 个 handler 未做逐一行为回归。** 保证来自：codemod 采用**白名单式精确匹配**
   （只改「签名 + `try` + `catch{const message = ...}` + `return NextResponse.json({message},{status})`」
   这一种确切形状，其余一律跳过并输出报告）+ 7 个例外全部手工处理 + 干跑结果与人工侦察**逐条吻合**
   （111 文件 / 132 可转换 / 7 跳过 = 139）+ `tsc` 与真机构建通过。
   **这是「结构性论证 + 抽样实测」，不是「全量实证」。** 未逐一比对每个路由改造前后的状态码。
5. **`statusOverride` 是唯一绕过统一判据的口子。** 目前只有工作区代理使用，但它给了后人滥用的空间。
   若后续出现第 2、第 3 个使用者，应改为在 `BffError` 上加语义化工厂（如 `BffError.gateway()`）而非继续用 override。
6. **`Cache-Control: no-store` 是双保险（有意冗余）。** `withBff`（`ensureNoStore`）
   与 `next.config.ts`（`/api/:path*` 头）**各加一次**，防「某条路由不走 `withBff` 就漏了」。
   代价是排查时要知道**有两处**，只改一处不会立刻表现变化。
7. **111 处「手写内联 message 响应」仍不经 `bffError`。**
   `app/api/**` 里仍有 111 处 `NextResponse.json({ message: "..." }, { status: 400/409/... })`
   （业务校验分支，如「登录报文不能为空。」）。这些状态码是**显式写死的、不脆弱**，
   故不属本次要根治的抗模式；但它们的**文案与错误码未纳入统一字典**，将来做 i18n（第 8 期）时是同一类工作量。

### S3 —— 说明性（不是缺陷）

8. **后端未重跑 `mvn test`。** 本束**未改后端任何文件**（`git status` 无 `lqeduBack/` 条目），
   故未执行第 1 道门禁。若要求「每束必跑」，这是一处流程口径差异，如实说明。
9. **UI 侧错误文案未统一。** `withBff` 只作用于 route handler，各 `*-content.tsx` 仍自行决定
   如何展示 `message`。这符合「不改 UI」的约束，但意味着**前端展示层**没有对应的统一化收益。
10. **冒烟脚手架在仓库外、未纳入版本控制。** `D:/lqedu-test/bff-smoke/` 与 `D:/lqedu-test/bff-codemod/`
    可复用但无 CI 保护。若要长期用，建议把 codemod 的干跑报告与冒烟脚本收进仓库 `tools/`（待用户定夺，未擅自新增目录）。

### 4.1 本束过程中发现并修掉的「元问题」

- **冒烟脚本自身 bug（差点误导结论）**：`probe()` 忘了把只作可读标记的 `--bare` 从 `$@` 中 `shift` 掉，
  被原样传给 curl → `curl: option --bare: is unknown`，**两条探针静默未执行却报 FAIL**。
  已修为「消费该标记」+「curl 退出码非 0 时显式 `[FAIL] curl 未执行成功`」。
  **通用教训：脚本中的装饰性参数必须显式消费，否则它会作为真参数被传下去。**
- **`lib/labs/*` 与 `public/lab-placeholders/*.html` 的 CRLF 假象（复现一次）**：
  在 `git status` 显示 modified，但 `git diff --stat` 为空。已用**显式路径提交**规避，未误纳入。

---

## 5. 明确未做 / 不做

| 项 | 说明 |
|---|---|
| 不套 `withBff` 的两处例外改为统一形式 | **不做**：OAuth 的 302 契约与代理的流式透传是真实约束，硬统一会破坏行为 |
| P0-2 整体鉴权改造 | **不做**（需单独立项）：仍为单一内存 Basic 账号，业务身份靠请求头/路径参数自报 |
| 移除 `oauth` 里对 `displayLabel` 的 `includes("教师")` | **不做**：那是**业务判断**（默认角色推断），不是错误嗅探 |
| 前端 i18n / 错误码字典 | 归第 8 期 |
| `lib/labs/*` 去 mock | 归第 6 期 |

---

## 6. 后续建议（按优先级）

1. **补「按路径前缀强制角色」**（§4-S1-1）—— 这是本束**唯一没改善**的安全面。
2. **补前端最小测试基建 + `normalizeError()` 单测**（§4-S1-3）。它是全站状态码的唯一判据，
   值得有一条「判定顺序表」驱动的表驱动测试。
3. 第 8 期收尾时，把 §4-S2-7 的 111 处内联文案一并纳入字典。
4. 若长期保留 codemod/冒烟脚本，收进仓库 `tools/`（**需用户先同意新增目录**）。

---

## 附录：复现命令

```bash
# 1) 假后端
node D:/lqedu-test/bff-smoke/fake-backend.mjs            # 监听 127.0.0.1:8082

# 2) 生产服务（密钥需与自签脚本一致）
cd lqedu-frontend
SESSION_SECRET='bff-smoke-secret-9f3a71c4d28b46e5b0af' \
BACKEND_API_PUBLIC_URL='http://127.0.0.1:8082' \
node node_modules/next/dist/bin/next start -p 3100

# 3) 自签令牌（写进 D:/lqedu-test/bff-smoke/token-{admin,student}.txt）
SIGN_SECRET='bff-smoke-secret-9f3a71c4d28b46e5b0af' \
node D:/lqedu-test/mint-session.js <userId> admin admin

# 4) 冒烟
bash D:/lqedu-test/bff-smoke/smoke.sh          # 期望 PASS=9 FAIL=0
# 5) 杀掉假后端后重跑 → 第 6 段自动生效，覆盖「后端不可达 → 503」
```

**注意**：`curl` 打 localhost 必须带 `--noproxy '*'`（本机有 `HTTP_PROXY`，否则无服务也返回 502）。
停止服务用 PowerShell 的 `Get-NetTCPConnection -LocalPort <port> -State Listen` + `Stop-Process -Force`
（`taskkill /PID` 在 Git Bash 里必失败）。
