package cn.sec.hn.lqedu.console.service;

import java.util.List;
import java.util.Optional;

/**
 * 平台固定服务目录：协议与端口由底座统一规划，部署时只填主机地址。
 */
public final class ServiceCatalog {

    public record Entry(String code, String name, String protocol, int port,
                        String healthPath, String description) {
    }

    public static final List<Entry> ENTRIES = List.of(
            new Entry("gateway", "API 网关", "HTTP", 8080, "/actuator/health", "统一入口与路由"),
            new Entry("iam", "身份与权限", "HTTP", 8081, "/actuator/health", "账号、角色与认证"),
            new Entry("academic", "教务服务", "HTTP", 8082, "/actuator/health", "课程、班级与教学计划"),
            new Entry("lab", "实训服务", "HTTP", 8083, "/actuator/health", "实验环境与工作区"),
            new Entry("audit", "审计服务", "HTTP", 8084, "/actuator/health", "操作审计与留痕"),
            new Entry("ops", "运营中后台", "HTTP", 8085, "/actuator/health", "机构租户、公告、内容审核与工单"),
            new Entry("scheduler", "调度服务", "HTTP", 8090, "/actuator/health", "作业调度与队列"),
            new Entry("provisioner", "资源供给", "HTTP", 8091, "/actuator/health", "容器与算力供给"),
            new Entry("node-agent", "节点代理", "HTTP", 9100, "/actuator/health", "节点注册与心跳"),
            new Entry("console-api", "基座控制服务", "HTTP", 8099, "/api/v1/ping", "基座前后端一体（API :8099 + 控制台 :8088）"),
            new Entry("student-web", "学生端前端", "HTTP", 3000, "/", "学生学习与实训门户（直达登录）"),
            new Entry("ops-web", "运营中后台前端", "HTTP", 3001, "/", "业务运营与教务管理工作台（直达登录）"),
            new Entry("teacher-web", "教师端前端", "HTTP", 3002, "/", "教师授课与批改工作台（直达登录）")
    );

    private ServiceCatalog() {
    }

    public static Optional<Entry> find(String code) {
        return ENTRIES.stream().filter(entry -> entry.code().equals(code)).findFirst();
    }
}
