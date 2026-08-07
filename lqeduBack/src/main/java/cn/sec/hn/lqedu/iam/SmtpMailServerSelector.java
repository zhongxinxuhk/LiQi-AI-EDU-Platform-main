package cn.sec.hn.lqedu.iam;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

@Component
public class SmtpMailServerSelector {

    public SmtpMailConfigRecord selectAvailable(List<SmtpMailConfigRecord> servers, String purpose) {
        if (servers.isEmpty()) {
            return null;
        }
        LocalDate today = LocalDate.now();
        for (SmtpMailConfigRecord server : servers) {
            if (!server.enabled()) {
                continue;
            }
            if (server.purposes() != null && !server.purposes().isBlank()
                    && !matchesPurpose(server.purposes(), purpose)) {
                continue;
            }
            if (server.maxDailySends() <= 0) {
                continue;
            }
            int effectiveSentCount = today.equals(server.lastSentDate()) ? server.dailySentCount() : 0;
            if (effectiveSentCount >= server.maxDailySends()) {
                continue;
            }
            return server;
        }
        return null;
    }

    private boolean matchesPurpose(String configuredPurposes, String targetPurpose) {
        return Arrays.stream(configuredPurposes.split(","))
                .map(String::trim)
                .anyMatch(targetPurpose::equals);
    }
}
