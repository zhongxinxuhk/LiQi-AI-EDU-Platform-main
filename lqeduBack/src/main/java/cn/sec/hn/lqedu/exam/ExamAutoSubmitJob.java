package cn.sec.hn.lqedu.exam;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** 数据库存储待收卷任务，重启后继续扫描；多实例依靠事务锁和唯一约束去重。 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name="lqedu.exams.auto-submit-enabled",havingValue="true",matchIfMissing=true)
public class ExamAutoSubmitJob {
    private static final Logger log=LoggerFactory.getLogger(ExamAutoSubmitJob.class);
    private final ExamWorkflowRepository repository;
    private final ExamWorkflowService service;
    public ExamAutoSubmitJob(ExamWorkflowRepository repository,ExamWorkflowService service) {
        this.repository=repository;this.service=service;
    }
    @Scheduled(fixedDelayString="${lqedu.exams.auto-submit-delay-ms:5000}")
    public void runBatch() {
        for(var attempt:repository.dueAttempts(100)) {
            try { service.autoSubmit(attempt.examId(),attempt.studentId()); }
            catch(Exception e) {
                log.error("Exam auto-submit failed: exam={}, student={}",attempt.examId(),attempt.studentId(),e);
                // 单份坏数据不能阻塞本批其他答卷；失败项一分钟后重试。
                try { repository.deferAutoSubmit(attempt); }
                catch(Exception retryError) { log.error("Cannot defer failed exam auto-submit",retryError); }
            }
        }
    }
}
