package cn.sec.hn.lqedu.exam;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ExamAutoSubmitSchedulingTest {
    @Test void configuredJobActuallyRunsThroughSpringScheduler() {
        var repository=mock(ExamWorkflowRepository.class);
        var service=mock(ExamWorkflowService.class);
        var due=new ExamWorkflowDto.DueAttempt(UUID.randomUUID(),UUID.randomUUID());
        when(repository.dueAttempts(100)).thenReturn(List.of(due));
        try(var context=new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",Map.of("lqedu.exams.auto-submit-delay-ms","20")));
            context.registerBean(ExamWorkflowRepository.class,()->repository);
            context.registerBean(ExamWorkflowService.class,()->service);
            context.register(ExamAutoSubmitJob.class);
            context.refresh();
            verify(service,timeout(2000).atLeastOnce()).autoSubmit(due.examId(),due.studentId());
        }
    }
    @Test void switchDisablesWorkerForIsolatedContextsAndMaintenance() {
        try(var context=new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",Map.of("lqedu.exams.auto-submit-enabled","false")));
            context.register(ExamAutoSubmitJob.class);
            context.refresh();
            assertThat(context.getBeansOfType(ExamAutoSubmitJob.class)).isEmpty();
        }
    }
}
