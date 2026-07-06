package cn.sec.hn.lqedu.iam;

public record SmtpMailConfigResponse(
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
        int writeTimeoutMs
) {
}
