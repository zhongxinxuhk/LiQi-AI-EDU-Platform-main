package cn.sec.hn.lqedu.alert;

import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * 告警中心服务（第 5 期）。
 *
 * <p>只读列表 / 汇总 + 唯一的写入动作「确认」。数据由监控源在运行期写入
 * （数据源接入属第 7 期），本服务不制造任何告警数据。
 */
@Service
public class AlertService {
    private final AlertRepository repository;

    public AlertService(AlertRepository repository) {
        this.repository = repository;
    }

    public AlertPageResponse list(AlertSeverity severity, AlertStatus status, String query,
                                  int page, int pageSize) {
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 10), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        String normalizedQuery = clean(query);
        List<AlertResponse> items = repository.list(severity, status, normalizedQuery, normalizedPageSize, offset)
                .stream()
                .map(this::toResponse)
                .toList();
        long total = repository.count(severity, status, normalizedQuery);
        return new AlertPageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    public AlertSummaryResponse summary() {
        AlertSummaryRecord record = repository.summary();
        return new AlertSummaryResponse(
                record.critical(), record.warning(), record.info(),
                record.active(), record.acknowledged(), record.resolved());
    }

    /**
     * 确认告警（ACTIVE → ACKNOWLEDGED），记录处理人与处理时间。
     *
     * <p>口径：
     * <ul>
     *   <li>缺少操作人身份 → 400（处理人是本动作的必要信息，不允许匿名确认）；</li>
     *   <li>告警不存在 → 404；</li>
     *   <li>已确认 → 幂等返回原记录（不覆盖首个处理人）；</li>
     *   <li>已解决 → 409（坏状态流转要显式拒绝，不能装作成功）。</li>
     * </ul>
     */
    public AlertResponse acknowledge(UUID actorId, UUID alertId) {
        if (actorId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少操作人身份，无法确认告警。");
        }
        AlertRecord current = repository.findById(alertId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "告警不存在。"));
        if (current.status() == AlertStatus.RESOLVED) {
            throw new ApiException(HttpStatus.CONFLICT, "告警已解决，无需确认。");
        }
        if (current.status() == AlertStatus.ACKNOWLEDGED) {
            return toResponse(current);
        }
        return repository.acknowledge(alertId, actorId)
                .map(this::toResponse)
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "告警状态已变化，请刷新后重试。"));
    }

    private AlertResponse toResponse(AlertRecord record) {
        return new AlertResponse(
                record.id(),
                record.severity().name(),
                record.title(),
                record.source(),
                record.status().name(),
                record.handledByName(),
                record.handleNote(),
                record.handledAt(),
                record.createdAt());
    }

    private String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
