package cn.sec.hn.lqedu.workspace;

import java.util.UUID;

/** 停止工作区请求。userId 由 BFF 用服务端会话身份填充，前端无法指定他人。 */
public record WorkspaceStopRequest(UUID userId) {
}
