# Docker 中间件部署

PostgreSQL 使用 Docker 命名卷 `lqedu_postgres_data` 保存数据。命名卷由 Docker 管理，不受 Linux 宿主机 UID/GID、macOS ACL 或 Windows 文件共享权限影响，因此不要将 PostgreSQL 数据目录改回 `./data/postgres` 绑定挂载。

## 新部署

先复制 `.env.example` 为 `.env`，替换所有 `REPLACE_ME` 占位值；数据库、Redis、RabbitMQ 账号须与后端环境变量对应。已有命名卷的实例需要按服务自身方式变更账号，不能仅改 `.env` 并重建容器就视为完成密码轮换。

在本目录执行：

```sh
docker compose up -d
docker compose ps
```

Linux 服务器、macOS Docker Desktop 和 Windows Docker Desktop 均使用同一份 `docker-compose.yml`。端口只绑定到 `127.0.0.1`；生产环境请通过反向代理或内网访问，不要直接暴露数据库端口。

## 从旧版绑定目录迁移

旧版若使用 `./data/{postgres,redis,rabbitmq}` 绑定挂载，先备份，再在停机窗口内执行迁移。脚本会停止三个中间件、复制完整数据目录、修正容器用户所有权并重启服务；原目录不会删除。

Linux/macOS/WSL/Git Bash：

```sh
sh docker/scripts/migrate-bind-mounts-to-volumes.sh
docker compose -f docker/docker-compose.yml ps
```

Windows PowerShell：

```powershell
.\docker\scripts\migrate-bind-mounts-to-volumes.ps1
docker compose -f .\docker\docker-compose.yml ps
```

迁移后验证：

```sh
docker exec lqedu-postgres psql -U root -d lqedu_main -c 'select current_database(), current_user;'
```

若三个服务均显示 `healthy` 且查询成功，即表示挂载权限问题已消除。

## Linux 宿主机前置项

Redis 的 `Memory overcommit must be enabled` 不是容器配置错误，需要在 Linux 宿主机执行一次并持久化：

```sh
echo 'vm.overcommit_memory = 1' | sudo tee /etc/sysctl.d/99-lqedu-redis.conf
sudo sysctl --system
sysctl vm.overcommit_memory
```

最后一条命令应输出 `vm.overcommit_memory = 1`。不要在 Compose 的 `sysctls` 中设置它：该内核参数属于宿主机，Docker 容器通常无权修改。
