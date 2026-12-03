package cn.sec.hn.lqedu.scheduler.job;

public record JobClaimRequest(String workerId, Integer leaseSeconds) {
}
