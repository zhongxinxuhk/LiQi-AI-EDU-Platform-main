package cn.sec.hn.lqedu.academic;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AcademicIamLinkageTest {

    @Test
    @DisplayName("教师邀请教职工/管理员入学生班时，IAM 单角色互斥拦截并拒绝落库")
    void inviteNonStudentBlockedByIamExclusivity() {
        AcademicRepository repo = mock(AcademicRepository.class);
        AcademicIamClient iamClient = mock(AcademicIamClient.class);
        AcademicService service = new AcademicService(repo, iamClient);

        UUID orgId = UUID.randomUUID();
        UUID classId = UUID.randomUUID();
        UUID teacherId = UUID.randomUUID();
        UUID anotherTeacherId = UUID.randomUUID();

        ClassRecord cls = new ClassRecord(
                classId, orgId, null, null, "AI-1", "人工智能1班", "TEACHING", 2026,
                "CODE01", true, "TEACHER_APPROVAL", "ACTIVE", 0, 0, 1
        );
        when(repo.findClassById(classId)).thenReturn(Optional.of(cls));
        when(repo.teacherOwnsClass(classId, teacherId)).thenReturn(true);
        doThrow(new ApiException(HttpStatus.CONFLICT, "单角色互斥拦截：教师禁止作为学生加入班级。"))
                .when(iamClient).assertStudentsEligible(eq(orgId), eq(List.of(anotherTeacherId)));

        ApiException ex = assertThrows(ApiException.class, () ->
                service.inviteStudents(classId, new ClassMembersUpdateRequest(List.of(anotherTeacherId), teacherId)));
        assertEquals(HttpStatus.CONFLICT, ex.status());
        verify(repo, never()).inviteStudents(any(), any(), any());
    }

    @Test
    @DisplayName("学生通过免审班级码入班时，自动触发 IAM 资格校验与学生角色定型绑定")
    void directJoinCodeTriggersIamStudentBinding() {
        AcademicRepository repo = mock(AcademicRepository.class);
        AcademicIamClient iamClient = mock(AcademicIamClient.class);
        AcademicService service = new AcademicService(repo, iamClient);

        UUID orgId = UUID.randomUUID();
        UUID classId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();

        ClassRecord cls = new ClassRecord(
                classId, orgId, null, null, "AI-2", "大模型实训班", "TEACHING", 2026,
                "JOIN99", true, "DIRECT", "ACTIVE", 0, 0, 1
        );
        when(repo.findClassByJoinCode("JOIN99")).thenReturn(Optional.of(cls));
        when(repo.requestJoinByCode(eq(classId), eq(studentId), eq("ACTIVE"), eq("JOIN_CODE_DIRECT"), any()))
                .thenReturn(new ClassMembershipRecord(classId, studentId, "ACTIVE", "JOIN_CODE_DIRECT"));

        ClassMembershipResponse resp = service.joinClassByCode(new ClassJoinRequest(studentId, "JOIN99", "申请加入"));
        assertEquals("ACTIVE", resp.status());
        verify(iamClient).assertStudentsEligible(orgId, List.of(studentId));
        verify(iamClient).bindStudentIfUnassigned(orgId, studentId);
    }
}
