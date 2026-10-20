package cn.sec.hn.lqedu.exam;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** 写流程 DTO：学生题面与教师参考答案使用不同类型，禁止意外泄题。 */
public final class ExamWorkflowDto {
    private ExamWorkflowDto() {}
    public record QuestionInput(String type, String stem, List<String> options,
                                List<String> referenceAnswer, BigDecimal score) {}
    public record Create(UUID courseId, String title, String description, OffsetDateTime startAt,
                         OffsetDateTime endAt, int durationMinutes, List<QuestionInput> questions) {}
    public record Paper(UUID id, UUID courseId, String title, String description, String status,
                        OffsetDateTime startAt, OffsetDateTime endAt, int durationMinutes,
                        BigDecimal totalScore, UUID createdBy) {}
    public record Question(UUID id, String type, String stem, List<String> options, BigDecimal score) {}
    public record TeacherQuestion(UUID id, String type, String stem, List<String> options,
                                  BigDecimal score, List<String> referenceAnswer) {}
    public record Attempt(OffsetDateTime startedAt, OffsetDateTime deadlineAt, boolean autoSubmitEnabled) {}
    public record AnswerInput(UUID questionId, List<String> answer) {}
    public record Draft(long revision, OffsetDateTime savedAt, List<AnswerInput> answers) {}
    public record SaveDraft(Long revision, List<AnswerInput> answers) {}
    public record Submit(Long revision, List<AnswerInput> answers) {
        public Submit(List<AnswerInput> answers) { this(0L, answers); }
    }
    public record DueAttempt(UUID examId, UUID studentId) {}
    public record ReviewScore(UUID questionId, BigDecimal score) {}
    public record Review(List<ReviewScore> scores) {}
    public record ReviewView(Paper exam, UUID studentId, List<TeacherQuestion> questions, Result result) {}
    public record AnswerResult(UUID questionId, List<String> answer, BigDecimal score) {}
    public record Result(UUID id, String status, BigDecimal score, OffsetDateTime submittedAt,
                         List<AnswerResult> answers, String submissionSource) {}
    public record StudentView(Paper exam, Attempt attempt, OffsetDateTime serverNow,
                              List<Question> questions, Result result, Draft draft) {}
    public record SubmissionSummary(UUID studentId, String studentName, String status,
                                    BigDecimal score, OffsetDateTime submittedAt) {}
    public record TeacherView(Paper exam, List<TeacherQuestion> questions,
                              List<SubmissionSummary> submissions) {}
}
