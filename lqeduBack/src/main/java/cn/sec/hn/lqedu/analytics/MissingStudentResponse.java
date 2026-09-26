package cn.sec.hn.lqedu.analytics;

import java.util.List;
import java.util.UUID;

public record MissingStudentResponse(
        List<StudentEntry> items,
        long total
) {
    public record StudentEntry(UUID studentId, String studentName, String username) {
    }
}