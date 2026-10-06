package cn.sec.hn.lqedu.course;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseTemplateServiceTest {

    @Mock
    private CourseTemplateRepository repository;

    @InjectMocks
    private CourseTemplateService service;

    @Test
    void list_clampsPagingBounds() {
        when(repository.list(anyInt(), anyInt())).thenReturn(List.of());
        when(repository.count()).thenReturn(0L);

        CourseTemplatePageResponse response = service.list(0, 999);

        assertThat(response.page()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(100);
        verify(repository).list(100, 0);
    }

    @Test
    void list_secondPageComputesOffsetAndClampsSmallPageSize() {
        when(repository.list(anyInt(), anyInt())).thenReturn(List.of());
        when(repository.count()).thenReturn(0L);

        CourseTemplatePageResponse response = service.list(3, 1);

        assertThat(response.page()).isEqualTo(3);
        assertThat(response.pageSize()).isEqualTo(10);
        verify(repository).list(10, 20);
    }

    @Test
    void list_mapsRecordsToResponses() {
        UUID id = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        when(repository.list(anyInt(), anyInt())).thenReturn(List.of(new CourseTemplateRecord(
                id, "标准课程模板", "描述", "ACTIVE", 2, 5, 7, now, now)));
        when(repository.count()).thenReturn(1L);

        CourseTemplatePageResponse response = service.list(1, 20);

        assertThat(response.total()).isEqualTo(1);
        CourseTemplateResponse item = response.items().get(0);
        assertThat(item.id()).isEqualTo(id);
        assertThat(item.name()).isEqualTo("标准课程模板");
        assertThat(item.status()).isEqualTo("ACTIVE");
        assertThat(item.chapterCount()).isEqualTo(2);
        assertThat(item.experimentCount()).isEqualTo(5);
        assertThat(item.usageCount()).isEqualTo(7);
    }
}
