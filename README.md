# 砺器 AI 实训平台（LiQi AI EDU Platform）

> **来源与署名（不得移除）**
>
> - 项目：LiQi AI 实训平台（砺器 / LiQi-AI-EDU-Platform）
> - 原始仓库：<https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main>
> - 开发者 / 维护者：XU ZHONGXIN
> - 版权人：海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究所
> - 联系方式：mail@sec.hn.cn
> - 许可：[LiQi AI EDU Platform Non-Commercial License 1.0](./LICENSE)

面向人工智能实训教学的一体化平台，覆盖学生、教师、管理员三端，提供课程与实验管理、在线实验工作区、自动评测、算力与资源管理、审计合规等能力。项目由 Next.js 前端、Spring Boot 后端和 Docker 中间件三部分组成。

> **许可性质**：本仓库源码开放，允许非商业使用、修改与分发，**禁止商业用途**。因包含非商业限制，本协议不属于 OSI 定义的开源许可证，属于 source-available（源码开放）许可。商业授权请联系 <mail@sec.hn.cn>。

## 目录

- [核心能力](#核心能力)
- [技术栈](#技术栈)
- [系统结构](#系统结构)
- [目录说明](#目录说明)
- [快速开始](#快速开始)
- [配置说明](#配置说明)
- [生产部署要点](#生产部署要点)
- [常用命令](#常用命令)
- [文档](#文档)
- [贡献约定](#贡献约定)
- [许可证与署名](#许可证与署名)

## 核心能力

| 端 | 能力 |
| --- | --- |
| 学生端 | 课程学习、课表、实验与在线工作区、考试、竞赛、AI 助手、通知、个人资料 |
| 教师端 | 课程管理、实验任务、成绩评分、学习监控、AI 教学工具 |
| 管理端 | 用户与角色、课程/实验模板、镜像/存储/算力资源、监控告警、审计与合规、系统设置 |
| 后端 | SM2 登录挑战、会话鉴权、IAM、教务组织、实验工作区、审计日志、中间件健康检查、Flyway 数据库迁移 |
| 基础设施 | PostgreSQL、Redis、RabbitMQ 本地编排；可选的 Docker + gVisor 实验环境供给（默认关闭） |

## 技术栈

**前端（`lqedu-frontend`）**

- Next.js 16（App Router）、React 19、TypeScript 5
- Tailwind CSS v4、shadcn/ui、Ant Design 6
- jose（会话 JWT）、sm-crypto（SM2 登录加密）
- 中文文案位于 `messages/zh.json`

**后端（`lqeduBack`）**

- Java 17、Spring Boot 4.1
- Spring Security、Spring Data Redis、Spring AMQP / RabbitMQ Stream
- PostgreSQL + Flyway
- gRPC、WebSocket、Thymeleaf
- Maven Wrapper（`./mvnw`）

**中间件（`docker/`）**

- PostgreSQL 16.6、Redis 7.4、RabbitMQ 3.13（management）
- 端口仅绑定 `127.0.0.1`：`7432` / `8379` / `7672`（RabbitMQ 管理台 `17672`）

## 系统结构

```text
浏览器
  │
  ▼
Next.js 16 前端（:3000）
  │  /api/* Route Handlers、会话与登录挑战
  ▼
Spring Boot 4 后端（:8080）
  ├── PostgreSQL  :7432  （Flyway 迁移）
  ├── Redis       :8379  （会话 / 缓存）
  └── RabbitMQ    :7672  （异步任务 / 消息）
```

前端通过 `lqedu-frontend/lib/backend-api.ts` 统一访问后端；开发环境默认 `http://127.0.0.1:8080`，生产环境默认 `https://eduspi.sec.hn.cn`，可用环境变量覆盖。

## 目录说明

```text
.
├── lqedu-frontend/        Next.js 前端（学生 / 教师 / 管理员三端）
│   ├── app/               路由与页面
│   ├── components/        业务组件与 UI 组件
│   ├── lib/               API 封装、鉴权与工具
│   └── messages/          中文文案
├── lqeduBack/             Spring Boot 后端
│   └── src/main/
│       ├── java/          IAM、教务、实验工作区、审计等模块
│       └── resources/     配置与 Flyway 迁移脚本
├── docker/                本地中间件编排与迁移脚本
├── docs/                  架构、需求、部署与演进文档
└── backups/               数据库备份
```

## 快速开始

```bash
git clone https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main.git
cd LiQi-AI-EDU-Platform-main
```

### 环境要求

- Node.js 20.9+ 与 npm
- JDK 17+（后端使用 Maven Wrapper）
- Docker 与 Docker Compose v2

### 1. 启动中间件

```bash
cd docker
# 首次部署：参照 .env.explame 准备 docker/.env，并填入本地凭据
docker compose up -d
docker compose ps
```

三个服务应为 `healthy`。数据库默认库名 `lqedu_main`、用户 `root`、端口 `7432`；Redis 端口 `8379`；RabbitMQ 端口 `7672`。

> `docker/.env` 含敏感配置，请勿提交到公开仓库或随分发包外泄。

### 2. 启动后端

```bash
cd lqeduBack
./mvnw spring-boot:run
```

默认监听 `http://127.0.0.1:8080`。启动时会校验 PostgreSQL / Redis / RabbitMQ 连通性并执行 Flyway 迁移；中间件未就绪时会快速失败。

### 3. 启动前端

```bash
cd lqedu-frontend
npm install
npm run dev
```

打开 <http://localhost:3000>。三端登录入口：

- 学生：`/login`
- 教师：`/login/teacher`
- 管理员：`/login/admin`

前端后端地址、会话密钥等配置见 [`lqedu-frontend/README.md`](./lqedu-frontend/README.md) 与 `lqedu-frontend/.env.example`。

## 配置说明

后端配置位于 `lqeduBack/src/main/resources/application.properties`，敏感项一律通过环境变量注入（`LQEDU_*`）：

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `LQEDU_SERVER_PORT` | 后端端口 | `8080` |
| `LQEDU_DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://127.0.0.1:7432/lqedu_main` |
| `LQEDU_DB_USERNAME` / `LQEDU_DB_PASSWORD` | 数据库账号 | `root` / 空 |
| `LQEDU_REDIS_HOST` / `LQEDU_REDIS_PORT` / `LQEDU_REDIS_PASSWORD` | Redis | `127.0.0.1` / `8379` / 空 |
| `LQEDU_RABBITMQ_HOST` / `LQEDU_RABBITMQ_PORT` | RabbitMQ | `127.0.0.1` / `7672` |
| `LQEDU_CORS_ALLOWED_ORIGINS` | 前端跨域白名单 | 本地与 `https://edu.sec.hn.cn` |
| `LQEDU_PUBLIC_URL` / `LQEDU_INTERNAL_URL` | 对外 / 内网地址 | 见配置文件 |
| `LQEDU_PROVISIONER_ENABLED` | 是否启用 Docker 实验环境供给 | `false` |

生产环境还必须为前端配置 `SESSION_SECRET`、`AUTH_SM2_SEED`、`BACKEND_ADMIN_USERNAME`、`BACKEND_ADMIN_PASSWORD`；缺少时前端会拒绝启动，避免弱默认值上线。

## 生产部署要点

1. 使用 `docker compose` 启动中间件，数据库 / Redis / RabbitMQ 端口只绑定 `127.0.0.1`，通过内网或反向代理访问。
2. 后端构建：`cd lqeduBack && ./mvnw clean package`，以环境变量注入数据库与中间件凭据。
3. 前端构建：`cd lqedu-frontend && npm run build && npm run start`；如部署到 EdgeOne / Makers，服务端变量需在构建前配置。
4. Nginx 反向代理需同时转发 `/api/` 与 `/ws/`，并为 Next.js 配置静态资源缓存策略。
5. 将前端实际域名加入 `LQEDU_CORS_ALLOWED_ORIGINS`。
6. 首次上线后修改默认管理员密码，并检查审计日志与告警配置。

更完整的反向代理与中间件说明见 [`docs/宝塔Nginx后端API反向代理部署文档.md`](./docs/宝塔Nginx后端API反向代理部署文档.md) 和 [`docker/README.md`](./docker/README.md)。

## 常用命令

```bash
# 后端测试 / 构建
cd lqeduBack
./mvnw test
./mvnw clean package

# 前端检查 / 构建
cd lqedu-frontend
npm run lint
npm run build
```

## 文档

- [三端合并前端架构文档](./docs/三端合并前端架构文档.md)
- [前端页面架构设计](./docs/前端页面架构设计.md)
- [内测阶段模块开发实施顺序](./docs/内测阶段模块开发实施顺序.md)
- [后端中间件 Docker 启动文档](./docs/后端中间件Docker启动文档.md)
- [宝塔 Nginx 后端 API 反向代理部署文档](./docs/宝塔Nginx后端API反向代理部署文档.md)
- [开发进度评估与分布式演进计划](./docs/开发进度评估与分布式演进计划.md)

## 贡献约定

- 一个改动对应一个分支，提交前确保 lint / test / build 通过。
- 不提交真实凭据、数据库备份或本地环境文件。
- 提交贡献即表示同意按本项目 LICENSE 授权，并保留来源与开发者署名。

## 许可证与署名

本项目采用 **LiQi AI EDU Platform Non-Commercial License 1.0**：

- ✅ 允许：个人学习、教学、科研、公益等非商业用途下的使用、复制、修改与分发。
- ✅ 允许：非商业性质的 SaaS / 托管部署，但必须在显著位置保留来源与开发者署名。
- ❌ 禁止：任何商业用途，包括收费 SaaS、商业产品集成、商业交付 / 外包 / 培训，以及以广告、引流、数据变现等方式获利。
- 📌 要求：任何分发、公开部署或衍生作品，必须在界面、文档和仓库中显著展示项目名称、原始仓库地址、版权人及开发者信息，且不得移除、遮挡或篡改。

商业授权请联系 **<mail@sec.hn.cn>**。完整条款以 [LICENSE](./LICENSE) 为准。

### 来源与署名（不得移除）

```text
项目名称：LiQi AI 实训平台（砺器 / LiQi-AI-EDU-Platform）
原始仓库：https://github.com/zhongxinxuhk/LiQi-AI-EDU-Platform-main
开发者：XU ZHONGXIN
版权人：海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究所
联系方式：mail@sec.hn.cn
许可证：LiQi AI EDU Platform Non-Commercial License 1.0
```

---

Copyright © 2025-2026 海口希灵赛斯网络科技有限责任公司 × 通用人工智能安全研究所。保留所有权利；除 LICENSE 明确授予的权利外，未经书面许可不得使用。