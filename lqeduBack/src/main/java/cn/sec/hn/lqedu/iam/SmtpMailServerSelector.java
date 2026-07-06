package cn.sec.hn.lqedu.iam;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
public class SmtpMailServerSelector {

    public SmtpMailConfigRecord selectAvailable(List<SmtpMailConfigRecord> servers) {
        if (servers.isEmpty()) {
            return null;
        }
        LocalDate today = LocalDate.now();
        for (SmtpMailConfigRecord server : servers) {
            if (!server.enabled()) {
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
}
