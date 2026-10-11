package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * 方法级授权的唯一判定口径（P0-2 子束 3）。
 *
 * <p>判定只绑定「请求能解析出的 actor」，且自 {@code dual} 起启用：{@code legacy} 保持
 * 「升级本批代码零行为变化」（旧头是自证身份，校验它既无安全收益、又会误伤仓库外直连工具）。
 * 完整模式语义与策略矩阵见《P0-2 鉴权模型改造立项报告》§五·补。
 *
 * <p>本类不接触 HTTP：路由层（{@link MethodAuthorizationInterceptor}）负责解析注解与路径变量；
 * 服务层（workspaces / 班级加入 / 审计自助）通过 {@link #bindActorIdentity} /
 * {@link #restrictActorFilter} 复用同一判定。两侧都可用纯单测覆盖。
 */
@Service
public class AuthorizationService {

    /** admin 恒为超集：角色矩阵里 admin 一列全部放行（含 self 归属端点）。 */
    private static final String ADMIN_ROLE = "admin";

    private final boolean enforcementEnabled;
    private final boolean tokenActorRequired;

    public AuthorizationService(@Value("${lqedu.auth.mode:legacy}") String rawMode) {
        AuthMode mode = AuthMode.from(rawMode);
        this.enforcementEnabled = mode != AuthMode.legacy;
        this.tokenActorRequired = mode == AuthMode.bearer;
    }

    /** 方法级授权是否启用：legacy 下整体休眠（零行为变化）。 */
    public boolean enforcementEnabled() {
        return enforcementEnabled;
    }

    /** bearer 下业务端点只可能以令牌到达；用于拦截器的防御性兜底分支。 */
    public boolean tokenActorRequired() {
        return tokenActorRequired;
    }

    public boolean isAdmin(List<String> actorRoles) {
        return containsRole(actorRoles, ADMIN_ROLE);
    }

    /** 角色命中（任一，忽略大小写）；admin 恒为超集。 */
    public boolean hasAnyRole(List<String> actorRoles, String... required) {
        if (isAdmin(actorRoles)) {
            return true;
        }
        for (String role : required) {
            if (containsRole(actorRoles, role)) {
                return true;
            }
        }
        return false;
    }

    /** {@code @RequireAnyRole} 的判定：未命中抛 403。 */
    public void requireAnyRole(List<String> actorRoles, String[] required) {
        if (!hasAnyRole(actorRoles, required)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无权限访问该功能。");
        }
    }

    /** {@code @RequireSelfOrAdmin} 的判定：admin 或「路径身份 == actor」放行，否则 403。 */
    public void requireSelfOrAdmin(UUID actorId, List<String> actorRoles, UUID pathValue) {
        if (isAdmin(actorRoles)) {
            return;
        }
        if (pathValue != null && pathValue.equals(actorId)) {
            return;
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "只能访问本人的数据。");
    }

    /**
     * 入参身份绑定（workspaces 的 body.userId / query.userId、班级加入的 body.studentId）。
     *
     * <p>规则：actor 存在且与入参不一致 → 403（拒绝「以他人身份调用」）；actor 存在 → 以 actor
     * 为准（入参不参与业务）；actor 缺失（legacy 模式或 legacy 直连工具的过渡路径）→ 沿用入参，
     * 与改造前逐字一致（该回退由子束 4 随旧路径一并删除）。
     */
    public UUID bindActorIdentity(UUID actorUserId, UUID requestedUserId) {
        if (!enforcementEnabled || actorUserId == null) {
            return requestedUserId;
        }
        if (requestedUserId != null && !requestedUserId.equals(actorUserId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "请求身份与登录身份不一致。");
        }
        return actorUserId;
    }

    /**
     * 审计自助过滤（{@code GET /api/admin/audit/logs} 被 BFF 自助路由复用）。
     *
     * <p>规则：非 admin 的 actor 传入他人 actorUserId → 403；非 admin → 强制按本人过滤
     * （防止「任意已认证用户查全站审计」）；admin / 无 actor → 原样返回入参。
     */
    public UUID restrictActorFilter(UUID actorUserId, boolean admin, UUID requestedActorId) {
        if (!enforcementEnabled || actorUserId == null || admin) {
            return requestedActorId;
        }
        if (requestedActorId != null && !requestedActorId.equals(actorUserId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "只能查询本人的审计日志。");
        }
        return actorUserId;
    }

    private static boolean containsRole(List<String> roles, String role) {
        for (String candidate : roles) {
            if (candidate != null && candidate.equalsIgnoreCase(role)) {
                return true;
            }
        }
        return false;
    }
}
