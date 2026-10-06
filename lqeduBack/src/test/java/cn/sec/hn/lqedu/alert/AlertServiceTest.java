package cn.sec.hn.lqedu.alert;

import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlertServiceTest {

    @Mock
    private AlertRepository repository;

    @InjectMocks
    private AlertService service;

    private final UUID alertId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();

    @Test
    void list_clampsPagingBounds() {
        when(repository.list(any(), any(), any(), anyInt(), anyInt())).thenReturn(List.of());
        when(repository.count(any(), any(), any())).thenReturn(0L);

        AlertPageResponse response = service.list(null, null, null, 0, 999);

        assertThat(response.page()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(100);
        verify(repository).list(eq(null), eq(null), eq(null), eq(100), eq(0));
    }

    @Test
    void list_secondPageComputesOffsetAndClampsSmallPageSize() {
        when(repository.list(any(), any(), any(), anyInt(), anyInt())).thenReturn(List.of());
        when(repository.count(any(), any(), any())).thenReturn(0L);

        AlertPageResponse response = service.list(AlertSeverity.CRITICAL, AlertStatus.ACTIVE, "  GPU  ", 3, 1);

        assertThat(response.page()).isEqualTo(3);
        assertThat(response.pageSize()).isEqualTo(10);
        verify(repository).list(eq(AlertSeverity.CRITICAL), eq(AlertStatus.ACTIVE), eq("GPU"), eq(10), eq(20));
    }

    @Test
    void acknowledge_missingActor_throwsBadRequest() {
        assertThatThrownBy(() -> service.acknowledge(null, alertId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).findById(any());
    }

    @Test
    void acknowledge_unknownAlert_throwsNotFound() {
        when(repository.findById(alertId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.acknowledge(actorId, alertId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void acknowledge_resolvedAlert_throwsConflictWithoutUpdate() {
        when(repository.findById(alertId)).thenReturn(Optional.of(alert(AlertStatus.RESOLVED)));

        assertThatThrownBy(() -> service.acknowledge(actorId, alertId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(repository, never()).acknowledge(any(), any());
    }

    @Test
    void acknowledge_alreadyAcknowledged_isIdempotent() {
        AlertRecord acknowledged = alert(AlertStatus.ACKNOWLEDGED);
        when(repository.findById(alertId)).thenReturn(Optional.of(acknowledged));

        AlertResponse response = service.acknowledge(actorId, alertId);

        assertThat(response.status()).isEqualTo("ACKNOWLEDGED");
        verify(repository, never()).acknowledge(any(), any());
    }

    @Test
    void acknowledge_activeAlert_recordsHandler() {
        when(repository.findById(alertId)).thenReturn(Optional.of(alert(AlertStatus.ACTIVE)));
        AlertRecord updated = new AlertRecord(alertId, AlertSeverity.CRITICAL, "GPU 离线", "GPU 调度器",
                AlertStatus.ACKNOWLEDGED, actorId, "张老师", null, OffsetDateTime.now(), OffsetDateTime.now());
        when(repository.acknowledge(alertId, actorId)).thenReturn(Optional.of(updated));

        AlertResponse response = service.acknowledge(actorId, alertId);

        assertThat(response.status()).isEqualTo("ACKNOWLEDGED");
        assertThat(response.handledByName()).isEqualTo("张老师");
    }

    @Test
    void summary_mapsAllCounters() {
        when(repository.summary()).thenReturn(new AlertSummaryRecord(1, 2, 3, 4, 5, 6));

        AlertSummaryResponse response = service.summary();

        assertThat(response.critical()).isEqualTo(1);
        assertThat(response.warning()).isEqualTo(2);
        assertThat(response.info()).isEqualTo(3);
        assertThat(response.active()).isEqualTo(4);
        assertThat(response.acknowledged()).isEqualTo(5);
        assertThat(response.resolved()).isEqualTo(6);
    }

    private AlertRecord alert(AlertStatus status) {
        return new AlertRecord(alertId, AlertSeverity.CRITICAL, "GPU 离线", "GPU 调度器", status,
                null, null, null, null, OffsetDateTime.now());
    }
}
