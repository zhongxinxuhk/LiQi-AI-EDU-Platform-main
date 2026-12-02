# FORGE AI LAB Frontend

## Backend API URL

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

后端 CORS 白名单在 `lqeduBack/src/main/resources/application.properties` 的
`lqedu.cors.allowed-origins` 配置。上线时需要把 EdgeOne 前端实际域名加入后端环境变量：

```bash
LQEDU_CORS_ALLOWED_ORIGINS=https://你的前端域名,http://localhost:3000,http://127.0.0.1:3000
```

## Getting Started

First, run the development server:

```bash
npm run dev
# or
yarn dev
# or
pnpm dev
# or
bun dev
```

Open [http://localhost:3000](http://localhost:3000) with your browser to see the result.

You can start editing the page by modifying `app/page.tsx`. The page auto-updates as you edit the file.

This project uses [`next/font`](https://nextjs.org/docs/app/building-your-application/optimizing/fonts) to automatically optimize and load [Geist](https://vercel.com/font), a new font family for Vercel.

## Learn More

To learn more about Next.js, take a look at the following resources:

- [Next.js Documentation](https://nextjs.org/docs) - learn about Next.js features and API.
- [Learn Next.js](https://nextjs.org/learn) - an interactive Next.js tutorial.

You can check out [the Next.js GitHub repository](https://github.com/vercel/next.js) - your feedback and contributions are welcome!

## Deploy on Vercel

The easiest way to deploy your Next.js app is to use the [Vercel Platform](https://vercel.com/new?utm_medium=default-template&filter=next.js&utm_source=create-next-app&utm_campaign=create-next-app-readme) from the creators of Next.js.

Check out our [Next.js deployment documentation](https://nextjs.org/docs/app/building-your-application/deploying) for more details.
