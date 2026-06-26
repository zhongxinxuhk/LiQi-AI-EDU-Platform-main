# 后端中间件 Docker 启动文档

## 1. 中间件清单

后端当前从 `lqeduBack/pom.xml` 拉出的中间件依赖如下：

| 中间件 | 后端依赖 | 用途 | 本地访问 |
| --- | --- | --- | --- |
| PostgreSQL | `org.postgresql:postgresql`、`spring-boot-starter-flyway`、`flyway-database-postgresql` | 主业务库、数据库迁移 | `127.0.0.1:5432` |
| Redis | `spring-boot-starter-data-redis` | 缓存、验证码、限流、会话等后续能力预留 | `127.0.0.1:6379` |
| RabbitMQ | `spring-boot-starter-amqp`、`spring-rabbit-stream` | 异步消息、事件流能力预留 | AMQP `127.0.0.1:5672`，管理台 `127.0.0.1:15672` |

## 2. 账号信息

| 中间件 | 数据库/虚拟主机 | 用户名 | 密码 |
| --- | --- | --- | --- |
| PostgreSQL | `lqedu_main` | `root` | `REDACTED_ARCHIVE` |
| Redis | - | - | `REDACTED_ARCHIVE` |
| RabbitMQ | `/` | `admin` | `REDACTED_ARCHIVE` |

说明：`lqedu_main` 是当前基础库名称，后续分库时不要直接改名，建议新增独立库或 schema，并通过环境变量覆盖后端连接配置。

## 3. 部署原则

数据库和基础中间件层按稳定优先处理，统一放在独立的基础设施编排文件中，不和后续教学环境资源编排混在一起。

当前基础设施编排文件：

```text
docker/infra/docker-compose.yml
```

服务清单：

| 中间件 | 服务名 | 容器名 | 数据卷 |
| --- | --- | --- | --- |
| PostgreSQL | `postgres` | `lqedu-postgres` | `lqedu_postgres_data` |
| Redis | `redis` | `lqedu-redis` | `lqedu_redis_data` |
| RabbitMQ | `rabbitmq` | `lqedu-rabbitmq` | `lqedu_rabbitmq_data` |

说明：

- 基础设施统一启动、统一停止、统一查看状态。
- PostgreSQL、Redis、RabbitMQ 仍使用独立命名数据卷，避免后续教学环境资源编排误删基础数据。
- 所有端口只绑定 `127.0.0.1`，默认不对局域网或公网暴露。
- 容器使用 `restart: always`、健康检查、日志轮转，降低本机重启和日志撑爆磁盘的风险。
- 后续教学环境资源编排单独放置，例如 `docker/teaching/docker-compose.yml`，不要写入 `docker/infra/docker-compose.yml`。

## 4. 启动基础设施

启动 PostgreSQL、Redis、RabbitMQ：

```bash
docker compose -f docker/infra/docker-compose.yml up -d
docker compose -f docker/infra/docker-compose.yml ps
```

查看全部日志：

```bash
docker compose -f docker/infra/docker-compose.yml logs -f
```

只查看单个服务日志：

```bash
docker compose -f docker/infra/docker-compose.yml logs -f postgres
docker compose -f docker/infra/docker-compose.yml logs -f redis
docker compose -f docker/infra/docker-compose.yml logs -f rabbitmq
```

## 5. 连通性验证

PostgreSQL：

```bash
docker exec -it lqedu-postgres psql -U root -d lqedu_main -c "select current_database(), current_user;"
```

Redis：

```bash
docker exec -it lqedu-redis redis-cli -a 'REDACTED_ARCHIVE' ping
```

RabbitMQ：

```bash
docker exec -it lqedu-rabbitmq rabbitmq-diagnostics -q ping
```

RabbitMQ 管理台：

```text
http://127.0.0.1:15672
```

登录账号：`admin` / `REDACTED_ARCHIVE`

## 6. 停止和维护

停止全部基础设施：

```bash
docker compose -f docker/infra/docker-compose.yml down
```

需要单独维护某个服务时，可以只停单个服务：

```bash
docker compose -f docker/infra/docker-compose.yml stop postgres
docker compose -f docker/infra/docker-compose.yml stop redis
docker compose -f docker/infra/docker-compose.yml stop rabbitmq
```

重新启动单个服务：

```bash
docker compose -f docker/infra/docker-compose.yml up -d postgres
docker compose -f docker/infra/docker-compose.yml up -d redis
docker compose -f docker/infra/docker-compose.yml up -d rabbitmq
```

日常维护禁止使用 `down -v`。`-v` 会删除数据卷，只能在确认废弃当前环境并准备重建数据时手动执行。

高风险重建命令：

```bash
docker compose -f docker/infra/docker-compose.yml down -v
```

## 7. 后端连接配置

后端默认配置已写入 `lqeduBack/src/main/resources/application.properties`：

```properties
spring.datasource.url=jdbc:postgresql://127.0.0.1:5432/lqedu_main
spring.datasource.username=root
spring.datasource.password=REDACTED_ARCHIVE
spring.data.redis.host=127.0.0.1
spring.data.redis.port=6379
spring.data.redis.password=REDACTED_ARCHIVE
spring.rabbitmq.host=127.0.0.1
spring.rabbitmq.port=5672
spring.rabbitmq.username=admin
spring.rabbitmq.password=REDACTED_ARCHIVE
```

实际文件使用环境变量优先，例如生产或分库部署时可以覆盖：

```bash
export SPRING_DATASOURCE_URL='jdbc:postgresql://127.0.0.1:5432/lqedu_main'
export SPRING_DATASOURCE_USERNAME='root'
export SPRING_DATASOURCE_PASSWORD='REDACTED_ARCHIVE'
export SPRING_DATA_REDIS_HOST='127.0.0.1'
export SPRING_DATA_REDIS_PORT='6379'
export SPRING_DATA_REDIS_PASSWORD='REDACTED_ARCHIVE'
export SPRING_RABBITMQ_HOST='127.0.0.1'
export SPRING_RABBITMQ_PORT='5672'
export SPRING_RABBITMQ_USERNAME='admin'
export SPRING_RABBITMQ_PASSWORD='REDACTED_ARCHIVE'
```

## 8. 后续分库准备

当前 PostgreSQL 只创建基础库 `lqedu_main`。后续分库建议按以下方式演进：

1. 保留 `lqedu_main` 作为主库。
2. 在 `docker/postgres/init/` 增加一次性初始化 SQL，用于新环境创建分库。
3. 后端通过环境变量或配置中心接入新增数据库，不在代码中硬编码分库地址。
4. Flyway 迁移按库拆分目录，例如 `classpath:db/migration/main`、`classpath:db/migration/audit`，避免不同库的迁移脚本混在一起。

注意：`docker/postgres/init/` 下的初始化 SQL 只会在 PostgreSQL 数据卷首次创建时执行。已有数据卷不会重复执行，已有环境需要手动执行新增 SQL。

## 9. 稳定性运维规范

### 9.1 PostgreSQL 备份

建议在升级镜像、变更 schema、导入大批数据前先备份：

```bash
mkdir -p backups/postgres
docker exec lqedu-postgres pg_dump -U root -d lqedu_main -Fc > backups/postgres/lqedu_main_$(date +%Y%m%d_%H%M%S).dump
```

恢复到新库时使用：

```bash
docker exec -i lqedu-postgres pg_restore -U root -d lqedu_main --clean --if-exists < backups/postgres/lqedu_main_YYYYMMDD_HHMMSS.dump
```

### 9.2 Redis 持久化

Redis 已开启 AOF：

```text
appendonly yes
appendfsync everysec
```

手动触发一次持久化检查：

```bash
docker exec -it lqedu-redis redis-cli -a 'REDACTED_ARCHIVE' info persistence
```

### 9.3 RabbitMQ 定义导出

RabbitMQ 数据卷会保存队列、交换机、绑定、用户等运行数据。重大变更前建议导出 definitions：

```bash
mkdir -p backups/rabbitmq
docker exec lqedu-rabbitmq rabbitmqctl export_definitions /tmp/definitions.json
docker cp lqedu-rabbitmq:/tmp/definitions.json backups/rabbitmq/definitions_$(date +%Y%m%d_%H%M%S).json
```

### 9.4 镜像升级原则

数据库和中间件镜像不要自动追 `latest`：

1. 先备份数据。
2. 在测试环境升级镜像并验证后端连接、迁移、消息收发。
3. 再改 `docker/infra/docker-compose.yml` 中对应服务的镜像版本。
4. 基础设施和教学资源环境分开升级，不放在同一轮变更里。

## 10. 教学环境资源编排边界

后续教学资源模块使用单独编排文件，例如：

```text
docker/teaching/docker-compose.yml
```

边界规则：

1. 教学资源容器不能写入 `docker/infra/docker-compose.yml`。
2. 教学资源不能复用基础设施数据卷名称。
3. 教学资源如需访问 PostgreSQL、Redis、RabbitMQ，通过后端服务或明确的环境变量连接，不直接改基础设施编排。
