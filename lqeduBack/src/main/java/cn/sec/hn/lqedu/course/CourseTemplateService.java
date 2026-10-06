package cn.sec.hn.lqedu.course;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 课程模板读取服务（第 5 期）。
 *
 * <p>当前只提供列表：章节数 / 实验数由 {@code chapters} JSONB 实时计算，
 * 不冗余存储（改模板不需要同步计数）。写入类能力（新建 / 编辑 / 复制 /
 * 从模板实例化课程）不在本批次范围内。
 */
@Service
public class CourseTemplateService {
    private final CourseTemplateRepository repository;

    public CourseTemplateService(CourseTemplateRepository repository) {
        this.repository = repository;
    }

    public CourseTemplatePageResponse list(int page, int pageSize) {
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 10), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<CourseTemplateResponse> items = repository.list(normalizedPageSize, offset).stream()
                .map(this::toResponse)
                .toList();
        return new CourseTemplatePageResponse(items, repository.count(), normalizedPage, normalizedPageSize);
    }

    private CourseTemplateResponse toResponse(CourseTemplateRecord record) {
        return new CourseTemplateResponse(
                record.id(),
                record.name(),
                record.description(),
                record.status(),
                record.chapterCount(),
                record.experimentCount(),
                record.usageCount(),
                record.createdAt(),
                record.updatedAt());
    }
}
