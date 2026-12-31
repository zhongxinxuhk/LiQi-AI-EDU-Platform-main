# FORGE AI LAB 砺器 · 生产与宝塔（Baota）部署指引

## 1. 基础设施一键启动（PostgreSQL / Redis / RabbitMQ / MinIO / Grafana Tempo）
```bash
cd deploy
docker compose -f docker-compose.infra.yml up -d
```
- **Tempo OTLP/HTTP 追踪端点**：`http://127.0.0.1:4318/v1/traces`
- 后端任意服务设置环境变量即可自动将 W3C `traceparent` 链路汇聚到 Tempo（满足 ACR-31）：
  ```bash
  export LQEDU_TRACING_OTLP_ENDPOINT=http://127.0.0.1:4318/v1/traces
  ```

## 2. 后端微服务（全量 Spring Boot 4.2.1 + Jetty 12，无 Tomcat）
```bash
mvn -f lqedu-platform/pom.xml package -DskipTests
```
| 服务 | 默认端口 | 说明 |
| :--- | :--- | :--- |
| `lqedu-console-api` | `8099` | 基座控制面（SQLite 单文件直连初始化，启动 ~2.2s） |
| `lqedu-gateway` | `8080` | 统一入口、JWT 鉴权、限流与 W3C 链路起点 |
| `lqedu-iam` | `8081` | 认证、多组织、飞书/学习通/CAS/LDAP/OIDC/SAML |
| `lqedu-academic` | `8082` | 教务与班级管理 |
| `lqedu-lab` | `8083` | 实验模板、评测用例、提交与自动评分 |
| `lqedu-audit` | `8084` | 业务审计日志 |
| `lqedu-scheduler` | `8090` | 作业调度、κ 当量、预约/借用/抢占 |
| `lqedu-provisioner` | `8091` | Docker / OpenStack / PVE 工作区供给与 Jupyter 代理 |
| `lqedu-node-agent` | `9100` | 宿主机节点资源采样与容器执行代理 |

## 3. 基座控制台前端（宝塔「网站 - 静态 HTML」部署）
```bash
cd lqedu-platform/console/lqedu-console-web && npm run build
```
1. 将 `dist/` 目录上传至宝塔静态站点根目录；
2. 无需重新编译，直接修改站点根目录下的 `env.js`（`window.__LQEDU_ENV__.apiBaseUrl`）指向 `lqedu-console-api` 域名/端口；
3. Nginx 伪静态配置 SPA 回退：`try_files $uri $uri/ /index.html;`。

## 4. 教学三端前端（宝塔「Node 项目」standalone 部署）
```bash
cd lqedu-frontend && npm run build
```
1. 上传 `.next/standalone/` 目录至服务器，入口命令：`PORT=3000 HOSTNAME=0.0.0.0 node server.js`；
2. 直接编辑同级 `runtime-config.json`（修改 `backendApiUrl`、`sessionSecret`、`authSm2Seed` 等），支持按文件修改时间热加载，无需重启构建；
3. 宝塔网站反向代理到 `http://127.0.0.1:3000` 并开启 WebSocket 支持（Jupyter 工作区代理）。

## 5. 上线前基座一键验收
```bash
python3 scripts/verify-console-acceptance.py
```
