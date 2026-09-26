package cn.sec.hn.lqedu.course;

import java.util.UUID;

/**
 * 资源新增请求。
 * 同 groupId 提交时视为新版本（version+1，旧版本保留）。
 * url 预留 MinIO 对象存储地址，未接入时可为空（仅登记元数据）。
 */
public record CourseResourceUpsertRequest(
        UUID groupId,
        String title,
        String type,
        String fileName,
        String mimeType,
        Long sizeBytes,
        String url
) {
}