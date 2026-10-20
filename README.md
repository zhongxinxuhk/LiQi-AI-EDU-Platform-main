# 立德启 AI 教育平台（LiQi AI EDU Platform）

面向高校 / 职院的 AI 实训平台 —— 三端（管理 / 教师 / 学生）+ 统一门户。

> **当前阶段与交付边界**：功能建设与内测准备。终端用户运营与真实业务运维由接手团队负责；
> 本仓库的职责是 **代码 + 接口预留 + 交接文档**。

## 组成

| 目录 | 内容 |
|---|---|
| `lqedu-frontend/` | Next.js 16（App Router）+ React 19 + TS + Ant Design 6；Tailwind 负责布局。浏览器全部请求经 `app/api/**`（BFF）转发后端，不直连 |
| `lqeduBack/` | Spring Boot 4.1 + JdbcTemplate + Flyway（迁移 `V1`–`V29`），JDK 17 |
| `docker/` | 本地中间件编排：PostgreSQL / Redis / RabbitMQ |
| `docs/` | 工程文档（地图见下） |

## 快速开始（本地）

1. **中间件**：见 `docker/README.md`（或 `docs/后端中间件Docker启动文档.md`）—— PG `7432` / Redis `8379` / RabbitMQ `7672`（管理台 `17672`）。
2. **后端**：复制 `lqeduBack/.env.example` → `lqeduBack/.env.local` 填值，然后 `cd lqeduBack && mvn spring-boot:run`（`8080`）。
3. **前端**：复制 `lqedu-frontend/.env.example` → `lqedu-frontend/.env.local` 填值，然后 `cd lqedu-frontend && npm install && npm run dev`（`3000`）。
4. 环境变量含义、生产必填项与「开发能跑、生产会挂」的坑：见 **`docs/环境变量总表.md`**。

## 交接必读（接手团队先看这三份）

1. **`docs/对接规格书.md`** —— 全部 Mock / 预留接口（15 项）：现状、期望契约（待确认项已显式列出）、替换位置、配置项、替换后验收方法。**滚动更新**。
2. **`docs/环境变量总表.md`** —— 两端环境变量全量：必填 / 可选 / 开发回退 / 生产差异。
3. **`docs/宝塔Nginx后端API反向代理部署文档.md`** —— 线上后端反代配置；前端托管于腾讯云 EdgeOne（服务端变量在构建期注入，改配置须重新构建部署）。

## 文档地图

| 文档 | 性质 |
|---|---|
| `docs/硬编码数据全量替换方案.md` §5.1 | **开发进度唯一台账**（滚动）；被问「做到哪了」先看它 |
| `docs/对接规格书.md`、`docs/环境变量总表.md` | 交接口径（滚动） |
| `docs/BFF全路由冒烟交付与自检报告.md`、`docs/第3期交付与自检报告.md` 等 | 交付自检记录（历史快照） |
| `docs/AntDesign重构与考试闭环交付-20261015.md` | 三端统一组件、考试流程、验收与剩余边界 |
| `docs/考试人工评阅与成绩发布-20261016.md` | 混合试卷人工评阅、单次发布、权限与并发校验 |
| `docs/考试答案保存与超时收卷-20261020.md` | 答案持久化、刷新恢复、多页冲突、后台收卷与历史考试升级保护 |
| `docs/三端合并前端架构文档.md`、`docs/前端页面架构设计.md`、`docs/前端项目初始化文档.md` | 历史设计文档；当前使用 Ant Design 6 / npm / Next 16，**以代码与最新交付报告为准** |
| `docker/README.md`、`docs/后端中间件Docker启动文档.md` | 中间件运维 |

## 提交前门禁

- 后端：`cd lqeduBack && mvn verify`（含嵌入式 PostgreSQL 集成测试）
- 前端：`cd lqedu-frontend && npm test && npx tsc --noEmit && npm run lint && npm run build`
