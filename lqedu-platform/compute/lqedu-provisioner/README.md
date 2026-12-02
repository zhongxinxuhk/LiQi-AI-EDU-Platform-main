# lqedu-provisioner

> 计算调度面 · 供给器 ｜ 端口 `8091` ｜ 依据 TD §6.4

## 用途

把调度决策变成真实环境：调用 ComputeProvider 拉起容器/虚拟机、预热镜像、挂载存储、回收产物、保存检查点。

## 职责边界

**负责**

- Provider SPI 的实现调度（Docker / OpenStack / PVE / Slurm）
- 环境启动与幂等销毁
- 镜像预热与产物回传 S3
- 工作区会话对外 API（迁移自 workspace 包）

**不负责**

- 放置决策（属 scheduler）
- 镜像仓库本身（Harbor/Glance 由底座登记）

## 数据存储

无自有库；状态以事件与幂等键表达，产物落 S3

## 依赖

- lqedu-node-agent（gRPC）
- lqedu-iam（校验用户）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl compute/lqedu-provisioner spring-boot:run
```

IDEA：运行配置 `lqedu-provisioner`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

代码已迁入（workspace 包 8 个文件，占位实现 markRunning 尚未替换）；P6 接真实 provisioner。

## 代码来源

lqeduBack 的 workspace 包


## 环境供给流程

```mermaid
sequenceDiagram
  autonumber
  participant SCH as lqedu-scheduler
  participant PROV as lqedu-provisioner
  participant SPI as Provider SPI
  participant AG as lqedu-node-agent
  participant RT as 运行环境
  participant S3 as S3 / MinIO

  SCH->>PROV: 放置决策 + LaunchSpec
  PROV->>SPI: 选择 Docker / OpenStack / PVE / Slurm
  PROV->>AG: gRPC 下发 launch（幂等键 attemptId）
  AG->>RT: 创建容器 / 虚拟机
  RT-->>AG: 启动结果 / 日志
  AG-->>PROV: 状态与心跳
  PROV->>S3: 产物 / 检查点回传
  PROV-->>SCH: RUNNING / 失败
```

- 上层不得出现 `if (provider == OPENSTACK)`；新增算力类型只扩展 SPI。
- 启动、停止、销毁必须幂等；重复指令不得重复创建资源。
- 工作区会话默认 TTL `PT4H`，到期回收并回传产物。
