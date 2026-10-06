package cn.sec.hn.lqedu.workspace;

/**
 * 实验工作区能力声明。
 *
 * <p>容器平台（Docker / K8s provisioner）接入前，{@code available} 为 false，
 * {@code message} 说明原因；前端据此禁用「进入实验控制台」并显式提示，
 * 不以「会话已创建」的假象冒充真实环境。
 */
public record WorkspaceCapabilityResponse(
        boolean available,
        String provisioner,
        String message
) {
}
