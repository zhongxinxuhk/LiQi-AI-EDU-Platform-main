package cn.sec.hn.lqedu.resource;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * 存储服务（第 7 期子束 1，管理端只读）。
 *
 * <p>数据来自 {@code sys_storage_bucket}（MinIO 桶缓存 / 预留表）—— 本服务不制造
 * 任何数据：表为空时页面呈现空态并标注「未接入 MinIO」，绝不回退到演示存储池。
 * 汇总（总容量 / 已用 / 可用 / 使用率）全部由真实行推导；字节数未知的行不参与
 * 计算（未知 != 0），总容量为 0 时使用率为 null。
 *
 * <p>鉴权沿用现有约定，由前端 BFF 层统一施加 {@code requireRole("admin")}。
 */
@Service
public class StorageService {

    /**
     * 本模块尚未接入的能力。
     *
     * <p>由后端声明、前端原样呈现：MinIO 数据源未接入前，页面不能把「暂无存储桶」
     * 当成「存储正常」。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "MinIO 数据源：未接入 —— 存储桶按 bucket 维度预留（sys_storage_bucket），接入后自动切换数据源",
            "存储桶运维（扩容 / 下线 / 生命周期策略）：未接入（本页只读，操作入口不开放）",
            "对象浏览与下载：未接入 —— 随 MinIO 接入启用"
    );

    private final StorageRepository repository;

    public StorageService(StorageRepository repository) {
        this.repository = repository;
    }

    /** 存储总览：桶列表 + 由真实行推导的汇总 + 未接入声明。 */
    public StorageOverviewResponse overview() {
        List<StorageBucketRecord> records = repository.listBuckets();
        List<StorageBucketResponse> buckets = records.stream()
                .map(StorageService::toResponse)
                .toList();
        return new StorageOverviewResponse(buckets, summarize(records), NOT_INTEGRATED);
    }

    private static StorageSummaryResponse summarize(List<StorageBucketRecord> records) {
        long totalBytes = records.stream()
                .map(StorageBucketRecord::totalBytes)
                .filter(Objects::nonNull)
                .mapToLong(Long::longValue)
                .sum();
        long usedBytes = records.stream()
                .map(StorageBucketRecord::usedBytes)
                .filter(Objects::nonNull)
                .mapToLong(Long::longValue)
                .sum();
        long availableBytes = totalBytes - usedBytes;
        Long usagePercent = totalBytes == 0 ? null : Math.round(usedBytes * 100.0 / totalBytes);
        return new StorageSummaryResponse(totalBytes, usedBytes, availableBytes, usagePercent);
    }

    private static StorageBucketResponse toResponse(StorageBucketRecord record) {
        return new StorageBucketResponse(
                record.id(),
                record.bucketName(),
                record.displayName(),
                record.totalBytes(),
                record.usedBytes(),
                record.objectCount(),
                record.updatedAt());
    }
}