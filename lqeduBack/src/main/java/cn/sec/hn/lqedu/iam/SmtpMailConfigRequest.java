package cn.sec.hn.lqedu.iam;

import java.util.UUID;

public record SmtpMailConfigRequest(
        UUID id,
        Boolean enabled,
        String host,
        Integer port,
        String username,
        String password,
        String protocol,
        String fromAddress,
        String fromName,
        Boolean authEnabled,
        Boolean starttlsEnabled,
        Boolean sslEnabled,
        Integer connectionTimeoutMs,
        Integer readTimeoutMs,
        Integer writeTimeoutMs,
        String description,
        Integer priority,
        Integer maxDailySends,
        String imapHost,
        Integer imapPort,
        Boolean imapSslEnabled,
        String purposes
) {
}
