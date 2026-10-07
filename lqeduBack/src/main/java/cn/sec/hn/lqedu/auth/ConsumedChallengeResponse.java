package cn.sec.hn.lqedu.auth;

/** 消费挑战的响应体：挑战内容供 BFF 校验信封完整性（digest / nonce / role）。 */
public record ConsumedChallengeResponse(String nonce, String role) {
}