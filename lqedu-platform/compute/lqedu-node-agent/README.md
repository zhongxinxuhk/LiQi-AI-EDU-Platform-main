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

本地文件（日志缓冲、spool）

## 依赖

- lqedu-provisioner（gRPC 长连接）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl compute/lqedu-node-agent spring-boot:run
```

IDEA：运行配置 `lqedu-node-agent`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

空骨架。P6 实施；单节点部署，不参与选主。

## 代码来源

无（新增）


## 心跳与指令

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
