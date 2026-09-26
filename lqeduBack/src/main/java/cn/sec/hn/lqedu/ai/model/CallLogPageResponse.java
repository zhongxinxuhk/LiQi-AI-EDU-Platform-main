package cn.sec.hn.lqedu.ai.model;

import java.util.List;

/** 调用审计分页结果，附带 Token 用量汇总。 */
public record CallLogPageResponse(
        List<CallLogResponse> items,
        long total,
        int page,
        int pageSize,
        long inputTokens,
        long outputTokens
) {
}