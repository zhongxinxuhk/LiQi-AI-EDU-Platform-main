# FORGE AI LAB 砺器 · 生产与宝塔（Baota）部署指引

## 1. 全栈一键启动（Docker Compose）

### 方式 A：仅启动基础设施（本地开发 / 宝塔宿主机跑进程）
```bash
cd deploy
docker compose -f docker-compose.infra.yml up -d
```

### 方式 B：全栈容器化（基础设施 + 9 个 Java 微服务 + 基座控制台 + 教学前端）
```bash
# 1. 准备生产密钥环境文件（务必替换所有默认密钥）
cp deploy/.env.production.example deploy/.env

# 2. 构建前后端产物
mvn -f lqedu-platform/pom.xml package -DskipTests
(cd lqedu-platform/console/lqedu-console-web && npm run build)
(cd lqedu-frontend && npm run build)

# 3. 启动全栈服务（自动开启 Redis 分布式限流、令牌版本核验、Outbox RabbitMQ 中继、W3C 链路追踪）
cd deploy
docker compose --env-file .env -f docker-compose.full.yml up -d --build
```
- **Tempo OTLP/HTTP 追踪端点**：`http://127.0.0.1:4318/v1/traces`
- 后端任意服务设置环境变量即可自动将 W3C `traceparent` 链路汇聚到 Tempo（满足 ACR-31）：
  ```bash
  export LQEDU_TRACING_OTLP_ENDPOINT=http://127.0.0.1:4318/v1/traces
  ```

### 方式 C：高可用负载均衡 + 纯内网隔离编排（生产推荐，`docker-compose.ha.yml`）
- **三网段零信任隔离**：`lqedu-internal`（`internal: true` 纯内网互访，零宿主机端口暴露）+ `lqedu-edge`（仅 `edge-lb` 对外暴露 `:80` 业务入口与 `:8088` 基座入口）+ `lqedu-egress`（供 `iam`/`console-api` 出向访问飞书/学习通/SMTP，无入向端口）。
- **唯一 Docker 控制权**：仅基座 `console-api` 挂载 `/var/run/docker.sock`，通过基座控制台「容器编排」页面与 `/api/v1/docker/**` 统一管控集群启停、重启与日志（强校验 Compose 项目白名单，禁止越权操控无关容器）。
- **多副本水平负载均衡**：`edge-lb`（[edge-lb.conf](./nginx/edge-lb.conf)）+ Docker 内置 DNS（5s 刷新）自动轮询分发流量至多副本 `gateway`、`iam`、`academic`、`lab`、`audit`、`scheduler`、`frontend`。
```bash
cp deploy/.env.production.example deploy/.env
docker compose --env-file deploy/.env -f deploy/docker-compose.ha.yml up -d --build
# 在线平滑扩缩容（例如将 gateway 扩至 3 副本）
docker compose --env-file deploy/.env -f deploy/docker-compose.ha.yml up -d --scale gateway=3
```

### 方式 D：宿主机基座 + 同机容器化业务负载均衡 + 外置扩展算力节点（`docker-compose.host-console.yml`，推荐生产）
- **多发行版与国产 OS 兼容矩阵**：官方支持 **Ubuntu (20.04/22.04/24.04)**、**Debian (11/12)**、**Rocky Linux (8/9)**、**openEuler (22.03/24.03 LTS)** 与 **银河麒麟高级服务器操作系统 V11 (Kylin V11)**（支持 `x86_64` / `aarch64` / `loongarch64`）。基座采用纯 Java 零 JNI Unix Socket 自动发现多路径 Docker/Podman Socket，并按 `GET /version` 动态协商兼容 API（覆盖 openEuler `docker-engine 18.09` v1.39 至 Docker 28+ 与 Podman）。部署前可先执行一键检测与授权脚本：
  ```bash
  bash scripts/setup-host-docker-compat.sh --check          # 巡检 OS/SELinux/KYSEC/Socket/JDK21
  sudo bash scripts/setup-host-docker-compat.sh --apply     # 自动授权 lqedu 访问 Socket 并写入 systemd drop-in
  ```
- **基座直跑宿主机**：`console-api`（`:8099`）与 `console-web`（`:8088`）统一作为「基座控制服务」直接部署在 Linux 宿主机（宝塔/systemd），脱离 Docker 故障域，全机仅宿主机基座进程有权访问容器引擎 Socket。
- **数据库持久化的弹性扩缩容与秒级顶替**：期望副本数与自动顶替策略保存在基座 SQLite `sys_docker_policy`（**不回写 `.env`**）；容器主动/被动停止时自动启动新副本顶替上线并实时注册，旧容器断网保留供人工提取日志或手动删除。
- **外置扩展计算资源**：学生 Docker / PVE LXC 实验容器经 Gateway 精细鉴权与配额控制后，由 `provisioner` 通过 `LQEDU_REMOTE_NODE_AGENT_URL` 在独立计算节点创建和托管。
```bash
cp deploy/.env.production.example deploy/.env
docker compose --env-file deploy/.env -f deploy/docker-compose.host-console.yml up -d --build
```

## 2. 宝塔（Baota）一键打包归集
```bash
# 归集已编译产物（如需从零全量构建请附加 --build）
./deploy/package-baota-release.sh
```
生成目录 `deploy/dist-release/forge-ai-lab-baota-<VERSION>/` 包含：
- `console-html/`：基座控制台静态 HTML（含可热改的 `env.js`）
- `frontend-standalone/`：教学前端 Next.js Standalone（含可热改的 `runtime-config.json`）
- `backend-jars/`：全部 9 个 Spring Boot 4.2.1 + Jetty 12 可执行 JAR
- `nginx/`：可直接粘贴至宝塔网站配置的 `baota-console.conf`（支持 SSE）与 `baota-frontend.conf`（支持 WebSocket）
- `SHA256SUMS.txt` & `RELEASE_MANIFEST.json`：发布完整性清单

## 3. 后端微服务端口清单（全量 Jetty 12，无 Tomcat）
| 服务 | 默认端口 | 说明 |
| :--- | :--- | :--- |
| `lqedu-console-api` | `8099` | 基座控制面（SQLite 单文件直连初始化，冷启 ~2.2s） |
| `lqedu-gateway` | `8080` | 统一入口、JWT 鉴权、限流与 W3C 链路起点 |
| `lqedu-iam` | `8081` | 认证、多组织、飞书/学习通/CAS/LDAP/OIDC/SAML |
| `lqedu-academic` | `8082` | 教务与班级管理 |
| `lqedu-lab` | `8083` | 实验模板、评测用例、提交与自动评分 |
| `lqedu-audit` | `8084` | 业务审计日志 |
| `lqedu-scheduler` | `8090` | 作业调度、κ 当量、预约/借用/抢占 |
| `lqedu-provisioner` | `8091` | Docker / OpenStack / PVE 工作区供给与 Jupyter 代理 |
| `lqedu-node-agent` | `9100` | 宿主机节点资源采样与容器执行代理 |

## 4. 基座控制台前端（宝塔「网站 - 静态 HTML」部署）
1. 将 `console-html/` 上传至宝塔静态站点根目录；
2. 无需重新编译，直接编辑根目录 `env.js`（`window.__LQEDU_ENV__.apiBaseUrl`）；
3. 粘贴 [baota-console.conf](./nginx/baota-console.conf) 至站点 Nginx 配置（关闭 `env.js` 缓存并开启 `/api/` SSE 流式反代）。

## 5. 教学三端前端（宝塔「Node 项目」standalone 部署）
1. 将 `frontend-standalone/` 上传至服务器，启动命令：`PORT=3000 HOSTNAME=0.0.0.0 node server.js`；
2. 直接编辑同级 `runtime-config.json`（修改 `backendApiUrl`、`sessionSecret`、`authSm2Seed` 等），按文件修改时间热加载；
3. 粘贴 [baota-frontend.conf](./nginx/baota-frontend.conf) 开启反代与 JupyterLab WebSocket 升级头。

## 6. 一键有序启停与全栈实机标准验收
```bash
# 按 6 阶段严格健康依赖顺序一键拉起宿主机基座 + Docker Compose 全栈集群：
#   Stage 0: 宿主机基座 (console-api :8099 + console-web :8088)
#   Stage 1: postgres / redis / rabbitmq / minio / tempo (service_healthy)
#   Stage 2: iam x2 (Flyway V1..V17 + service_healthy)
#   Stage 3: academic / audit / scheduler / lab / provisioner (service_healthy)
#   Stage 4: gateway x2 / frontend x2 (service_healthy)
#   Stage 5: edge-lb (127.0.0.1:18080 service_healthy)
bash scripts/stack-up.sh

# 全栈实机运行态标准测试（验证基座 SM2、Docker 集群、双通道自动注册、Redis/RabbitMQ 监控、edge-lb 业务闭环）
python3 scripts/verify-live-stack.py

# 平滑停止全栈（附加 --clean 同时清理测试数据卷）
bash scripts/stack-down.sh

# 离线静态/单机基座专项验收
python3 scripts/verify-console-acceptance.py

# 全栈端到端发布验收（版本一致性 + 基座实机 + 教学前端 Standalone + Compose 校验 + 宝塔包归集）
python3 scripts/verify-platform-e2e.py

# 生产上线后 11 服务实时健康巡检（9 后端 + 2 前端）
./scripts/healthcheck-stack.sh

# PostgreSQL 自动化压缩备份与 14 天滚动留存（建议写入 crontab 每日凌晨执行）
./scripts/backup-postgres.sh

# PostgreSQL 灾备校验与恢复（先校验 SHA256，附加 --yes 执行真实恢复）
./scripts/restore-postgres.sh backups/lqedu-pg-lqedu-<TIMESTAMP>.sql.gz --yes
```

> **可观测性**：`deploy/prometheus.yml` 提供全量微服务与 Tempo 的 Prometheus 抓取模板；全部 9 个微服务已统一启用 `server.shutdown: graceful`（20s 优雅停机宽限）与 Actuator `health,info,metrics`。
