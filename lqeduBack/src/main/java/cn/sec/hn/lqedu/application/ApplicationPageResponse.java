package cn.sec.hn.lqedu.application;

import java.util.List;

public record ApplicationPageResponse(List<ApplicationDetailResponse> items, long total, int page, int pageSize) {}
