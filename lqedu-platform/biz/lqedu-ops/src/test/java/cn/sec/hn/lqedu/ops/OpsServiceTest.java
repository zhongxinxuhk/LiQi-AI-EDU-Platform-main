package cn.sec.hn.lqedu.ops;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:ops_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=true",
        "lqedu.registry.enabled=false"
})
class OpsServiceTest {

    @Autowired
    private OpsService ops;

    @Test
    void fullOpsBackofficeLifecycleWorksEndToEnd() {
        // 1. Tenant profile & quota management
        Map<String, Object> tenant = ops.createTenant(Map.of(
                "orgCode", "hnu-ai",
                "orgName", "湖南人工智能学院",
                "planTier", "CAMPUS",
                "maxStudents", 1500,
                "monthlyGpuHours", 600,
                "contactName", "运营张老师"
        ));
        String tenantId = String.valueOf(tenant.get("id"));
        assertThat(tenant.get("status")).isEqualTo("ACTIVE");
        Map<String, Object> updatedTenant = ops.updateTenantStatus(tenantId, "SUSPENDED");
        assertThat(updatedTenant.get("status")).isEqualTo("SUSPENDED");

        // 2. Announcement publish -> public query -> read receipt
        Map<String, Object> ann = ops.createAnnouncement(Map.of(
                "title", "春季人工智能实训营开营通知",
                "content", "请各位同学于本周五前完成 GPU 实验环境自检。",
                "category", "ACTIVITY",
                "priority", "IMPORTANT",
                "pinned", true,
                "publishNow", false
        ), "ops-lead");
        String annId = String.valueOf(ann.get("id"));
        assertThat(ann.get("status")).isEqualTo("DRAFT");
        ops.publishAnnouncement(annId);
        List<Map<String, Object>> pub = ops.listPublicAnnouncements("stu-001", "STUDENT", "default");
        assertThat(pub).anyMatch(a -> annId.equals(String.valueOf(a.get("id"))) && Boolean.FALSE.equals(a.get("read")));
        ops.markAnnouncementRead(annId, "stu-001");
        List<Map<String, Object>> pubAfter = ops.listPublicAnnouncements("stu-001", "STUDENT", "default");
        assertThat(pubAfter).anyMatch(a -> annId.equals(String.valueOf(a.get("id"))) && Boolean.TRUE.equals(a.get("read")));

        // 3. Support ticket create -> reply -> resolve
        Map<String, Object> ticket = ops.createTicket(Map.of(
                "title", "PyTorch 实验环境无法拉起",
                "description", "启动工作区后提示配额不足",
                "category", "LAB_ENV",
                "priority", "HIGH"
        ), "stu-001", "李同学");
        String ticketId = String.valueOf(ticket.get("id"));
        assertThat(String.valueOf(ticket.get("ticket_no"))).startsWith("TK-");
        Map<String, Object> replied = ops.replyTicket(ticketId, "已为您所在班级临时扩容 20 GPU 小时，请重试。", "客服小王", "OPS");
        assertThat(replied.get("status")).isEqualTo("IN_PROGRESS");
        assertThat((List<?>) replied.get("replies")).hasSize(1);
        Map<String, Object> resolved = ops.updateTicketStatus(ticketId, "RESOLVED", "客服小王", "配额已扩容");
        assertThat(resolved.get("status")).isEqualTo("RESOLVED");

        // 4. Content review submit -> approve & feature
        Map<String, Object> rev = ops.submitReview(Map.of(
                "contentType", "LAB_TEMPLATE",
                "contentId", "lab-llm-lora-01",
                "contentTitle", "LoRA 微调实战实验模板",
                "tags", "大模型,微调,精选"
        ), "王教授");
        String revId = String.valueOf(rev.get("id"));
        Map<String, Object> approved = ops.decideReview(revId, "APPROVE", "内容审核员", "质量优秀，准予上架精选", true);
        assertThat(approved.get("status")).isEqualTo("APPROVED");
        assertThat(approved.get("featured")).isEqualTo(true);

        // 5. Overview KPIs reflect live data
        Map<String, Object> ov = ops.overview();
        assertThat(ov).containsKeys("tenants", "announcements", "tickets", "reviews", "pendingTodoTotal");

        // 6. User preference cross-device persistence
        Map<String, Object> savedPref = ops.saveUserPreference("stu-001", "notify_basic", "{\"course\":true,\"lab\":true}");
        assertThat(savedPref.get("saved")).isEqualTo(true);
        Map<String, String> prefs = ops.getUserPreferences("stu-001");
        assertThat(prefs).containsEntry("notify_basic", "{\"course\":true,\"lab\":true}");
        ops.saveUserPreference("stu-001", "notify_basic", "{\"course\":false,\"lab\":true}");
        assertThat(ops.getUserPreferences("stu-001")).containsEntry("notify_basic", "{\"course\":false,\"lab\":true}");
    }
}
