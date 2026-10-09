# BFF 全路由「桩后端」冒烟 —— 交付与自检报告

- 日期：2026-10-09
- 范围：`lqedu-frontend/app/api/**` —— **130 个路由文件 / 160 个 handler**
- 关联台账：`docs/硬编码数据全量替换方案.md` §5.1.4-38
- 结论：**7 阶段 0 违规**；发现并修复 2 处缺陷；5 条形状假设 500 记录为遗留

---

## 1. 动机

BFF（`app/api/**/route.ts`）是浏览器与后端之间唯一的通道。既有证据是**点状**的：
`withBff` 改造时用真实 HTTP 冒烟覆盖过 6 类状态码（无会话 401 / 角色不足 403 / 后端 4xx 透传 /
后端 5xx→502 脱敏 / 后端不可达→503 / 非法请求体→400），第 6 期对工作区代理做过路径与归属加固。
但**没有全量证据**证明每条路由都满足：无会话不放行、错角色必 403、后端故障必归一到契约状态码且不泄漏内部信息。

本批次用「桩后端 + 生产构建 + 自签会话」把这三条对全部 160 个 handler 逐条打穿。

## 2. 工具链（仓库外 `D:\lqedu-test\`，沿用既有惯例）

| 文件 | 用途 |
|---|---|
| `inventory-bff-routes-v3.cjs` | 从源码生成路由清单 `bff-routes.json`：130 文件 / 160 handler；动态段物化为 UUID 形状探测值；守卫分类（strict 50 / inline-role 63 / any-session 12 / 无守卫 5）；公开白名单 7 条 |
| `bff-stub-backend.mjs` | 桩后端（127.0.0.1:9099）：`json`（200 `{}`）/ `four`（404 + CANARY）/ `five`（500 + CANARY）三模式；`/__mode` `/__records` `/__reset` 控制面；记录每次请求的方法、路径、Authorization、actor 头、Content-Type |
| `mint-bff-scan-tokens.cjs` | 铸三枚 HS256 会话令牌（`bff-scan-admin` / `-teacher` / `-student`） |
| `bff-smoke.mjs` | 冒烟器：7 阶段逐 handler 打穿 + 断言 + JSON 报告 |
| `start-bff-stub.cmd` / `start-next-bffscan.cmd` / `build-frontend.cmd` | 启动与构建（含生产必需 env） |
| `bff-smoke-report-up.json` / `bff-smoke-report-down.json` / `bff-smoke-*.log` | 证据留存 |

## 3. 阶段口径与结果（7 阶段 0 违规）

| # | 阶段 | 会话 / 桩 | 断言口径 | 结果 |
|---|---|---|---|---|
| P1 | 无会话 | 无 Cookie / five | 守卫路由必须 4xx（2xx/3xx/5xx 均违例）；公开白名单不得 500；全局 CANARY 哨兵 | 160：401×77、403×75，其余 8 条 = 公开路由设计内 200×1 / 307×1 / 400×1 / 501×1 / 502×3（challenge、register、register/email-code 的「上游 500→502」）+ select-role 守卫前 400×1 |
| P2 | 错角色 | 不匹配令牌 / five | 113 个角色守卫文件全部 403 | 142 handler 全 403 |
| P3 | 后端 200（管道） | 正确角色 / json | 触达后端即记录转发；0 500 硬违规（形状不兼容单列） | 137 handler 实际转发；135×200 + 2×204；15×400（前置校验）；5 条形状假设 500（遗留）；501（OAuth 设计内）；502×1（avatar 设计内） |
| P4 | 头部防伪 | 正确角色 + 伪造头 / json | actor 取自会话、`X-LQEDU-Actor-*` 被剥离、Basic 在位 | 3 条代表路由（admin / student / workspaces）全部通过 |
| P5 | 上游 4xx 透传 | 正确角色 / four | 触达后端 → 404 且透传 canary 文案 | 140×404（139 条含 canary；avatar 为设计内通用文案）；15×400（前置校验）；logout 200 |
| P6 | 上游 5xx 脱敏 | 正确角色 / five | 触达后端 → 502 且**任何状态都不得含 canary** | **140×502，0 泄漏**；15×400；logout 200 |
| P7 | 后端不可达 | 正确角色 / 已停止 | 无 500/HTML；非公开路由不得静默 2xx；全局 CANARY 哨兵 | **141×503 + 1×502**（工作区代理网关语义）降级；15×400（前置校验）；log out 200（显式降级）；0 违规 |

（P3 与 P5/P6 的 15 条 400 为同一批「先做输入校验、未触达后端」的 handler，例如空报文登录、两步验证缺码、`{action}` 非法操作。）

## 4. 发现与处置

### 4.1 修复（2 处，随本批提交）

1. **`POST /api/auth/avatar` 非 multipart 请求体 500 → 400**
   直接 `request.formData()` 在 JSON 请求体上抛 `TypeError`，被 `withBff` 兜底升成 500，
   违反项目自己的「非法请求体 → 400」契约。改为 `.catch(() => null)` + 400
   （复用既有 `Api.common.badRequest` 文案，未新增 i18n 键）。
2. **工作区代理上游 5xx 不再原样透传**
   `workspaces/{sessionId}/proxy/{tool}/**` 此前把上游响应（含 5xx）连状态码与响应体
   原样透传，冒烟实测可把上游 500 的内部错误体（CANARY）直达浏览器 —— 与验收标准
   §七.5「5xx 对前端脱敏」冲突。改为：2xx / 4xx 保持工具语义原样透传；
   **上游 5xx 收敛为 502 + 通用文案**（服务端日志保留上游状态码），并在路由 Javadoc 写明例外。

### 4.2 设计内确认（不修，留痕）

1. `GET /api/auth/oauth/{provider}` 未知 provider → **501**（路由显式声明「尚未配置授权地址」）。
2. `GET /api/auth/avatar/{userId}` 上游 404 → 通用「请求的资源不存在。」（刻意不透传上游文案）。
3. 工作区代理「后端连不上」→ **502**（网关语义；由 `bffError` 的 `statusOverride` 实现）。
4. `POST /api/auth/logout` 后端不可达仍 **200**（审计写入显式 `.catch(()=>null)`，会话必须能在故障时退出）。

### 4.3 遗留（backlog，未修）

「后端返回 200 但 body 形状不合契约」时 5 条 handler 抛 500（`内部错误`，无信息泄漏）：

- `POST /api/auth/register`（空报文下对响应 `identity.roles` 解引用；真后端对空报文会 400，真环境不触发）
- `GET /api/student/ai/models`、`GET /api/student/ai/prompt-templates`、
  `GET /api/student/courses/{id}`、`GET /api/student/courses/{id}/assignments`（对响应直接 `.filter/.map`）

判定：属「BFF 信任后端形状」的既有设计而非缺陷；若后续收敛，建议「形状不符 → 502 上游故障」，
不得静默返回空数组（避免造假数据）。

## 5. 复现步骤

```powershell
cd D:\javacode\LiQi-AI-EDU-Platform-main
node D:\lqedu-test\inventory-bff-routes-v3.cjs     # 源码变更后先重建清单
node D:\lqedu-test\mint-bff-scan-tokens.cjs        # 铸会话令牌
D:\lqedu-test\build-frontend.cmd                   # 生产构建（CODEBUDDY_SAFE_DELETE_ENABLED=0）
Start-Process D:\lqedu-test\start-bff-stub.cmd -WindowStyle Hidden
Start-Process D:\lqedu-test\start-next-bffscan.cmd -WindowStyle Hidden
node D:\lqedu-test\bff-smoke.mjs                   # P1~P6（桩在线）
# 停掉 9099 桩后端后：
node D:\lqedu-test\bff-smoke.mjs                   # P7（后端不可达）
```

> 生产启动必需 env（`start-next-bffscan.cmd`）：`SESSION_SECRET`、`AUTH_SM2_SEED`、
> `BACKEND_API_PUBLIC_URL` / `BACKEND_API_URL` / `BACKEND_API_INTERNAL_URL`（本机冒烟统一指向 9099）、
> `BACKEND_ADMIN_USERNAME` / `BACKEND_ADMIN_PASSWORD`。

## 6. 自检不足（S1/S2/S3）

- **S2 · 桩 200 的形状是伪造的**：`{}` 不是任何真实后端契约样本，P3 的 5 条 500 只能人工判定，
  无法自动区分「BFF 脆弱」与「桩不真实」。要自动判定需按端点维护真实契约样本（成本高，暂不做）。
- **S2 · 工具链在仓库外**：清单器 / 冒烟器 / 桩均未入库，复现依赖本机 `D:\lqedu-test\`；是否入库待定。
- **S3 · actor 防伪是抽样实证**：P4 只抽 3 条代表路由，其余 157 handler 依赖
  「`backendAdminFetch` 为唯一写入点 + 同名头先剥离」的结构性论证（P1-8 已单测覆盖出口函数）。
- **S3 · 流式 / 大报文未覆盖**：工作区代理只测了 JSON 上游；multipart 只测了非法体路径，未测真实图片链路。
- **S3 · 并发 / 超时未覆盖**：全部请求串行、桩无延迟模式；BFF 超时行为不在本批口径内。

## 7. 对环境的新认知（已同步记忆）

- 生产启动**必须**同时提供 `SESSION_SECRET` 与 `AUTH_SM2_SEED`：缺后者时 `challenge` 等公开路由
  直接 500（`next dev` 有开发回退值，容易掩盖这个坑）。
- 桩后端场景下三个 `BACKEND_*_URL` 全部指向桩端口最稳（生产 `backendBaseUrl()` 优先取 `BACKEND_API_PUBLIC_URL`）。
