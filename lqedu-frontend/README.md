# FORGE AI LAB Frontend

## 后端 API 地址

前端访问后端的统一入口在 [`lib/backend-api.ts`](./lib/backend-api.ts)，配置文件在：

- [`.env.development`](./.env.development)：开发环境，默认 `BACKEND_API_URL=http://127.0.0.1:8080`
- [`.env.production`](./.env.production)：生产环境，默认 `BACKEND_API_URL=https://eduspi.sec.hn.cn`
- [`.env.example`](./.env.example)：可提交的变量清单模板

后端地址变量：

- `BACKEND_API_URL`：开发环境实际使用的后端地址；生产环境仅在未配置公网地址时兜底
- `BACKEND_API_INTERNAL_URL`：内网/开发后端地址，默认 `http://127.0.0.1:8080`
- `BACKEND_API_PUBLIC_URL`：公网/生产后端地址；生产环境优先使用，默认 `https://eduspi.sec.hn.cn`

前端服务端密钥也集中在 `.env` 文件中：

- `SESSION_SECRET`：Next.js 会话 JWT 签名密钥
- `AUTH_SM2_SEED`：登录挑战 SM2 密钥派生种子
- `BACKEND_ADMIN_USERNAME` / `BACKEND_ADMIN_PASSWORD`：前端 Route Handler 访问后端管理接口的 Basic 账号
- `CHAOXING_OAUTH_URL`：可选，未纳入后端统一托管的超星 OAuth 授权地址

生产环境如果缺少 `SESSION_SECRET`、`AUTH_SM2_SEED`、`BACKEND_ADMIN_USERNAME` 或 `BACKEND_ADMIN_PASSWORD`，前端服务端代码会直接报错，避免弱默认值上线。

腾讯云 Makers / EdgeOne 部署时，这些服务端变量会在 `next build` 阶段写入 Next.js server/edge bundle；修改控制台变量后必须重新构建部署才会生效。

后端 CORS 白名单在 `lqedu-platform/biz/lqedu-iam/src/main/resources/application.yml` 的
`lqedu.cors.allowed-origins` 配置。上线时需要把前端实际域名加入后端环境变量：

```bash
LQEDU_CORS_ALLOWED_ORIGINS=https://你的前端域名,http://localhost:3000,http://127.0.0.1:3000
```

## 本地开发

```bash
npm install
npm run dev
```

启动后访问 [http://localhost:3000](http://localhost:3000)。页面路由在 `app/`，组件在 `components/`，接口与会话封装在 `lib/`，中文文案在 `messages/`。

## 构建与运行

```bash
npm run build
npm run start
```

开发端口默认 `3000`，后端网关默认 `8080`。生产环境需按上文配置 `BACKEND_API_PUBLIC_URL`、`SESSION_SECRET`、`AUTH_SM2_SEED` 与服务端管理凭据。

## 第三方组件

前端直接使用的开源组件如下；版本以 `package.json` 和 `package-lock.json` 为准，许可条件以各上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Next.js | App Router、SSR 与构建 | https://github.com/vercel/next.js |
| React / React DOM | UI 运行时 | https://github.com/facebook/react |
| Ant Design | 组件库 | https://github.com/ant-design/ant-design |
| @ant-design/nextjs-registry | Ant Design 与 Next.js 集成 | https://github.com/ant-design/nextjs-registry |
| Base UI | 无样式交互组件 | https://github.com/mui/base-ui |
| shadcn/ui | 组件源码与 CLI | https://github.com/shadcn-ui/ui |
| Tailwind CSS | 样式与构建 | https://github.com/tailwindlabs/tailwindcss |
| tw-animate-css | Tailwind 动画扩展 | https://github.com/Wombosvideo/tw-animate-css |
| lucide-react | 图标 | https://github.com/lucide-icons/lucide |
| jose | JWT / JWE | https://github.com/panva/jose |
| sm-crypto-v2 | SM2 / SM3 / SM4 | https://github.com/Cubelrti/sm-crypto-v2 |
| class-variance-authority | 组件变体样式 | https://github.com/joe-bell/cva |
| clsx | className 合并 | https://github.com/lukeed/clsx |
| tailwind-merge | Tailwind 类名合并 | https://github.com/dcastil/tailwind-merge |

`TypeScript`、`ESLint`、`@types/*` 等仅用于开发和构建，未在上表逐项展开。
