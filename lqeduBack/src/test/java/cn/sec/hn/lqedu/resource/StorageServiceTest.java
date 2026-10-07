package cn.sec.hn.lqedu.resource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StorageServiceTest {

    private static final long GIB = 1024L * 1024 * 1024;

    @Mock
    private StorageRepository repository;

    @InjectMocks
    private StorageService service;

    private static StorageBucketRecord bucket(String name, Long total, Long used, Long objects) {
        return new StorageBucketRecord(UUID.randomUUID(), name, "冒烟·" + name,
                total, used, objects, OffsetDateTime.now());
    }

    @Test
    void overview_mapsBucketsAndComputesSummaryFromRealRows() {
        when(repository.listBuckets()).thenReturn(List.of(
                bucket("smoke-models", 5 * GIB, 3 * GIB, 12000L),
                bucket("smoke-datasets", GIB / 1024, GIB / 2048, 3L)));

        StorageOverviewResponse response = service.overview();

        assertThat(response.buckets()).hasSize(2);
        StorageBucketResponse first = response.buckets().get(0);
        assertThat(first.bucketName()).isEqualTo("smoke-models");
        assertThat(first.displayName()).isEqualTo("冒烟·smoke-models");
        assertThat(first.totalBytes()).isEqualTo(5 * GIB);
        assertThat(first.usedBytes()).isEqualTo(3 * GIB);
        assertThat(first.objectCount()).isEqualTo(12000L);
        assertThat(first.updatedAt()).isNotNull();

        StorageSummaryResponse summary = response.summary();
        assertThat(summary.totalBytes()).isEqualTo(5 * GIB + GIB / 1024);
        assertThat(summary.usedBytes()).isEqualTo(3 * GIB + GIB / 2048);
        assertThat(summary.availableBytes()).isEqualTo(summary.totalBytes() - summary.usedBytes());
        assertThat(summary.usagePercent()).isEqualTo(60L);
    }

    @Test
    void overview_emptyTableYieldsZerosAndUndefinedUsage() {
        when(repository.listBuckets()).thenReturn(List.of());

        StorageOverviewResponse response = service.overview();

        assertThat(response.buckets()).isEmpty();
        assertThat(response.summary().totalBytes()).isZero();
        assertThat(response.summary().usedBytes()).isZero();
        assertThat(response.summary().availableBytes()).isZero();
        assertThat(response.summary().usagePercent()).isNull();

        assertThat(response.notIntegrated()).hasSize(3);
        assertThat(response.notIntegrated()).allSatisfy(item -> assertThat(item).contains("未接入"));
    }

    @Test
    void overview_ignoresUnknownBytesAndUsageIsUndefinedWhenTotalZero() {
        when(repository.listBuckets()).thenReturn(List.of(
                bucket("smoke-a", null, null, null),
                bucket("smoke-b", 0L, 0L, 0L)));

        StorageSummaryResponse summary = service.overview().summary();

        assertThat(summary.totalBytes()).isZero();
        assertThat(summary.usedBytes()).isZero();
        assertThat(summary.usagePercent()).isNull();
    }

    @Test
    void overview_usagePercentRoundsToNearestInteger() {
        when(repository.listBuckets()).thenReturn(List.of(bucket("smoke-a", 3 * GIB, 2 * GIB, null)));

        assertThat(service.overview().summary().usagePercent()).isEqualTo(67L);
    }
}