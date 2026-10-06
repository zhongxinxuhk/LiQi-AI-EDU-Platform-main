package cn.sec.hn.lqedu.compliance;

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
class ComplianceServiceTest {

    @Mock
    private ComplianceRepository repository;

    @InjectMocks
    private ComplianceService service;

    @Test
    void list_mapsRecordsToResponsesAndCountsTotal() {
        UUID id = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        when(repository.list()).thenReturn(List.of(new ComplianceItemRecord(
                id, "IDENTITY", "统一身份认证接入", "已对接校园 CAS", "PASSED", 1, now, now)));

        ComplianceListResponse response = service.list();

        assertThat(response.total()).isEqualTo(1);
        ComplianceItemResponse item = response.items().get(0);
        assertThat(item.id()).isEqualTo(id);
        assertThat(item.category()).isEqualTo("IDENTITY");
        assertThat(item.title()).isEqualTo("统一身份认证接入");
        assertThat(item.description()).isEqualTo("已对接校园 CAS");
        assertThat(item.status()).isEqualTo("PASSED");
        assertThat(item.sortOrder()).isEqualTo(1);
    }

    @Test
    void list_returnsEmptyListWhenTableIsEmpty() {
        when(repository.list()).thenReturn(List.of());

        ComplianceListResponse response = service.list();

        assertThat(response.items()).isEmpty();
        assertThat(response.total()).isZero();
    }

    @Test
    void summary_computesRatePercentFromRealCounts() {
        when(repository.summary()).thenReturn(new ComplianceSummaryRecord(2, 1, 0, 3));

        ComplianceSummaryResponse response = service.summary();

        assertThat(response.passed()).isEqualTo(2);
        assertThat(response.partial()).isEqualTo(1);
        assertThat(response.inProgress()).isZero();
        assertThat(response.total()).isEqualTo(3);
        assertThat(response.ratePercent()).isEqualTo(67L);
    }

    @Test
    void summary_rateIsNullWhenNoItemsExist() {
        when(repository.summary()).thenReturn(new ComplianceSummaryRecord(0, 0, 0, 0));

        ComplianceSummaryResponse response = service.summary();

        assertThat(response.ratePercent()).isNull();
    }
}
