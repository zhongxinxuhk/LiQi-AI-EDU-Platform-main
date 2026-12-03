package cn.sec.hn.lqedu.scheduler.job;

public record JobTransitionRequest(String targetStatus, String reason) {
}
