# lqedu-node-agent

> 计算调度面 · 节点代理 ｜ 端口 `9100` ｜ 依据 TD §4.1 / §5.7

## 用途

部署在每台计算节点上的守护进程：上报 CPU/内存/加速卡实时余量，执行容器或虚拟机操作，回传日志流。

## 职责边界

**负责**

- 秒级资源采集与心跳（gRPC 双向流）
- 执行 launch/stop/destroy 指令
- 日志与指标流式回传

**不负责**

- 集群级调度决策
- 镜像构建

## 数据存储

本地文件（日志缓冲、spool）；当前心跳为无状态上报

## 依赖

- lqedu-scheduler（当前 HTTP 心跳；gRPC 双向流待接入）
- lqedu-provisioner（gRPC 长连接，后续）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl compute/lqedu-node-agent spring-boot:run
```

IDEA：运行配置 `lqedu-node-agent`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

P6 已完成节点资源采集与心跳上报（TD §6.1 / §6.6）：

- 每 5 秒采集本机 CPU、内存（JDK `OperatingSystemMXBean`）与配置的 GPU/镜像信息；
- 向 `lqedu-scheduler` 的 `POST /api/scheduler/nodes/heartbeat` 上报；
- 调度器默认 30 秒无心跳判定过期，节点不参与放置；
- 当前传输为 HTTP，TD §4.3 的 gRPC 双向流待后续接入；心跳载荷与调度侧语义保持不变。

运行示例：

```bash
LQEDU_NODE_ID=node-01 \
LQEDU_NODE_POOL_ID=pool-teaching \
LQEDU_NODE_IMAGE_IDS=image-jupyter,image-python \
LQEDU_NODE_TOTAL_GPU_COUNT=2 \
LQEDU_NODE_GPU_MODEL=A100 \
java -jar compute/lqedu-node-agent/target/lqedu-node-agent-0.1.0-exec.jar
```

端口：HTTP `9100`，gRPC `9190`（避免与同机调度器 `9090` 冲突）。调度器地址由 `LQEDU_SCHEDULER_URL` 覆盖，默认 `http://127.0.0.1:8090`。

## 代码来源

无（新增）


## 心跳与指令（目标态）

当前 P6 先向 `lqedu-scheduler` 发送 HTTP 心跳；下图是后续接入 gRPC 双向流后的目标链路。

```mermaid
sequenceDiagram
  autonumber
  participant AG as lqedu-node-agent
  participant PROV as lqedu-provisioner
  participant RT as 容器 / 虚拟机

  AG->>PROV: gRPC 双向流建连 + 节点注册
  loop 秒级心跳
    AG-->>PROV: CPU / 内存 / 加速卡余量
  end
  PROV->>AG: launch / stop / destroy
  AG->>RT: 执行容器 / VM 操作
  RT-->>AG: 状态 / 日志
  AG-->>PROV: 执行结果 + 日志流
```

- 只执行节点级操作，不做集群级调度决策。
- 心跳 TTL 30s；失联节点由调度面摘除并触发作业迁移。
- 日志流按作业 ID 多路复用，本地 spool 兜底断连重传。

## 第三方组件

本服务通过父 POM 与 `lqedu-common` 共享 [Spring Boot](https://github.com/spring-projects/spring-boot)、[Spring Framework](https://github.com/spring-projects/spring-framework)、[Jackson Databind](https://github.com/FasterXML/jackson) 和 [SLF4J API](https://github.com/qos-ch/slf4j)。下表只列本服务额外直接声明的依赖；版本以 `pom.xml` 为准，传递依赖以实际构建结果为准。各组件的许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Spring gRPC | 节点心跳与指令流，`spring-boot-starter-grpc-server` | https://github.com/spring-projects/spring-grpc |

以上仅列直接依赖，不展开 Maven 传递依赖。
