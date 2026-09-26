package cn.sec.hn.lqedu.ai.model;

import java.util.Map;
import java.util.UUID;

public record ChatRequest(
        UUID modelId,
        String prompt,
        UUID templateId,
        java.util.Map<String, String> variables
) {
}