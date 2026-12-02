package cn.sec.hn.lqedu.iam;

import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * LDAP 目录访问的窄接口。生产实现走 JNDI；测试可以注入内存假实现，
 * 但认证规则（搜索、用户绑定、属性映射）仍由 {@link LdapService} 决定。
 */
public interface LdapClient {

    LdapUser authenticate(LdapSettings settings, String username, char[] password);

    record LdapUser(String dn, Map<String, List<String>> attributes) {
    }

    record LdapSettings(
            URI endpoint,
            boolean startTls,
            int connectTimeoutMs,
            int readTimeoutMs,
            String bindDn,
            String bindPassword,
            String userBaseDn,
            String userFilter,
            String userDnPattern,
            List<String> returningAttributes
    ) {
    }

    class LdapAuthenticationException extends RuntimeException {
        public LdapAuthenticationException() {
            super("LDAP credentials rejected");
        }
    }

    class LdapUnavailableException extends RuntimeException {
        public LdapUnavailableException(Throwable cause) {
            super("LDAP directory unavailable", cause);
        }
    }

    class LdapConfigurationException extends RuntimeException {
        public LdapConfigurationException(String message) {
            super(message);
        }
    }
}