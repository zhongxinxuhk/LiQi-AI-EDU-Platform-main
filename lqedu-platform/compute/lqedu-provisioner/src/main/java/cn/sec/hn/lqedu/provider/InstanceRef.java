package cn.sec.hn.lqedu.provider;

import java.util.UUID;

/**
 * 实例引用；instanceId 为空时可按 attemptId 重新定位，用于幂等销毁。
 */
public record InstanceRef(String provider, String instanceId, UUID attemptId) {
}
