package cn.sec.hn.lqedu.compliance;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 等保合规服务（第 5 期，只读）。
 *
 * <p>检查项列表与评估结论均来自 {@code sys_compliance_item} 表 —— 本服务不制造任何
 * 数据：表为空时页面呈现空态，绝不回退到演示数据。检查项定义与状态更新（配置化写入
 * 能力）不在本批次范围内。
 *
 * <p>合规率按「通过项 / 总项数」由真实计数计算；总数为 0 时返回 {@code null}，
 * 页面显示「—」而不是 0% —— 0% 会被误读为「全不通过」。
 */
@Service
public class ComplianceService {
    private final ComplianceRepository repository;

    public ComplianceService(ComplianceRepository repository) {
        this.repository = repository;
    }

    public ComplianceListResponse list() {
        List<ComplianceItemResponse> items = repository.list().stream()
                .map(this::toResponse)
                .toList();
        return new ComplianceListResponse(items, items.size());
    }

    public ComplianceSummaryResponse summary() {
        ComplianceSummaryRecord record = repository.summary();
        Long ratePercent = record.total() == 0
                ? null
                : Math.round(record.passed() * 100.0 / record.total());
        return new ComplianceSummaryResponse(
                record.passed(), record.partial(), record.inProgress(), record.total(), ratePercent);
    }

    private ComplianceItemResponse toResponse(ComplianceItemRecord record) {
        return new ComplianceItemResponse(
                record.id(), record.category(), record.title(), record.description(),
                record.status(), record.sortOrder(), record.createdAt(), record.updatedAt());
    }
}
