# lqedu-common

> 公共契约库 ｜ 端口 `无` ｜ 依据 TD §4.1

## 用途

跨服务共享的 DTO、事件契约、错误码、加解密工具。**不含 Spring 依赖**，任何服务都可以安全引用。

## 职责边界

**负责**

- 实体与事件的公共定义
- 错误码与统一异常基类
- 加解密、ID 生成等无状态工具

**不负责**

- 业务逻辑
- Spring 配置与自动装配
- 数据库访问

## 数据存储

无（纯类库）

## 依赖

- jackson-databind（仅序列化契约）

## 运行

```bash
# 在 lqedu-platform 根目录
./mvnw -pl lqedu-common spring-boot:run
```

IDEA：运行配置 `lqedu-common`（已随仓库提供，Spring Boot 类型，支持 Debug）。

## 当前状态

已建立骨架；P1 起按需沉淀公共类型。不要把服务私有 DTO 塞进来。

## 代码来源

无（新增）


## 契约边界

- 只放跨服务共享的 DTO、错误码、事件契约与加解密工具，不依赖 Spring 容器。
- 不放任何服务私有 DTO、Repository、Controller 或业务状态机。
- 新增公共类型必须同时考虑序列化兼容与版本演进；破坏性变更需在 TD 中登记。

## 第三方组件

`lqedu-common` 是各 Java 服务共享的库，自身直接依赖如下；版本由父 POM 管理，许可条件以对应上游仓库的 `LICENSE` 为准。

| 组件 | 用途 | 上游仓库 |
| --- | --- | --- |
| Jackson Databind | JSON 序列化 | https://github.com/FasterXML/jackson |
| Spring Web | 共享 Web 类型与工具 | https://github.com/spring-projects/spring-framework |
| SLF4J API | 日志门面 | https://github.com/qos-ch/slf4j |

以上仅列直接依赖；各服务通过本模块间接使用这些组件。
