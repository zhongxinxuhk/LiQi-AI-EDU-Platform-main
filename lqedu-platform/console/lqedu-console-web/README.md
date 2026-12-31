# lqedu-console-web

> 系统底座 · 运维控制台 ｜ 端口 `8088` ｜ 依据 TD §8 全章

## 用途

vCenter 风格的运维台：左侧清单树、主区对象摘要与表格、底部最近任务面板。面向平台管理员，不面向师生。

## 职责边界

**负责**

- 数据源/中间件/算力节点的配置与观测
- 任务中心的实时进度与暂停/禁止
- 服务目录与告警
- 审计与密钥轮换

**不负责**

- 教学业务页面（属 lqedu-frontend）
- 业务数据查询

## 技术栈

- **Ant Design Pro**：`@umijs/max` 4 + `@ant-design/pro-components` 2 + `antd` 5
- 布局、菜单、权限分别由 umi max 的 `layout` / `access` / `initialState` 插件提供
- 与教学前端物理隔离，独立域名 `console.example`

## 目录

| 路径 | 说明 |
|---|---|
| `config/config.ts` | 路由、菜单、默认端口配置 |
| `public/env.js` | 运行时后端接口地址配置（构建后可直接修改 `dist/env.js`） |
| `src/app.tsx` | 运行时布局（Logo、标题、退出入口） |
| `src/pages/` | 概览与各功能页 |
| `src/services/console.ts` | 底座 API 封装 |
| `scripts/dev.mjs` | 固定 `127.0.0.1:8088` 启动 `max dev` |

## 运行

```bash
cd lqedu-platform/console/lqedu-console-web
npm install
npm run dev     # 固定启动在 http://127.0.0.1:8088
npm run build   # 产物在 dist/，可直接修改 dist/env.js 指向后端地址
```

IDEA：运行配置 `lqedu-console-web (dev)`（npm 类型，支持 Debug）。

## 与底座通信

- 后端接口地址统一由 `public/env.js`（打包后位于 `dist/env.js`）中的 `window.__LQEDU_ENV__.apiBaseUrl` 指定，默认直连 `http://127.0.0.1:8099`，无需配置 `.env` 环境变量。
- 如需部署到独立服务器或修改端口，直接编辑 `dist/env.js` 即可生效，无需重新编译。

## 当前状态

控制台骨架已按 Ant Design Pro 落地：概览页读取 `/api/v1/ping` 与 `/actuator/health`（15s 轮询），
数据源/中间件/算力节点/任务中心/审计为占位页，按 TD 后续里程碑接入。

## 代码来源

无（新增，基于 Ant Design Pro）


## 页面信息架构

- 概览：服务健康、告警、资源摘要。
- 资源：数据源、中间件、算力节点、存储桶；统一支持新增、编辑、探测、启停。
- 运维：任务中心、服务目录、审计查询与导出。
- 所有页面共享 Ant Design Pro 布局；登录页提供“系统信息与开源许可”入口，完整署名在“系统信息”页集中展示，侧边栏保留版本号。

## 第三方组件

控制台前端的直接依赖如下；版本以 `package.json` 和 `package-lock.json` 为准，许可条件以各上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Umi Max | 应用框架与路由 | https://github.com/umijs/umi |
| Ant Design Pro Components | 页面布局与 ProTable / ProCard | https://github.com/ant-design/pro-components |
| Ant Design | 基础组件库 | https://github.com/ant-design/ant-design |
| Ant Design Icons | 图标 | https://github.com/ant-design/ant-design-icons |
| React / React DOM | UI 运行时 | https://github.com/facebook/react |
| sm-crypto-v2 | 登录口令 SM2 加密 | https://github.com/Cubelrti/sm-crypto-v2 |

`TypeScript` 与 `@types/*` 仅用于开发和构建，未在上表逐项展开。
