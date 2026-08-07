package cn.sec.hn.lqedu.iam;

import java.time.LocalDate;
import java.util.UUID;

public record SmtpMailConfigResponse(
        UUID id,
        boolean enabled,
        String host,
        int port,
        String username,
        String password,
        boolean configured,
        String protocol,
        String fromAddress,
        String fromName,
        boolean authEnabled,
        boolean starttlsEnabled,
        boolean sslEnabled,
        int connectionTimeoutMs,
        int readTimeoutMs,
        int writeTimeoutMs,
        String description,
        int priority,
        int dailySentCount,
        LocalDate lastSentDate,
        int maxDailySends,
        String imapHost,
        int imapPort,
        boolean imapSslEnabled,
        String purposes
) {
}
