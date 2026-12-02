package cn.sec.hn.lqedu.iam;

import org.springframework.stereotype.Component;

import javax.naming.AuthenticationException;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.SizeLimitExceededException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.InitialLdapContext;
import javax.naming.ldap.LdapContext;
import javax.naming.ldap.StartTlsRequest;
import javax.naming.ldap.StartTlsResponse;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 基于 JDK JNDI 的 LDAP 实现。只支持 simple bind（含 StartTLS / LDAPS），
 * 不跟随 referral，不读取口令属性，并限制返回的属性数量与长度。
 */
@Component
public final class JndiLdapClient implements LdapClient {

    private static final String LDAP_CTX_FACTORY = "com.sun.jndi.ldap.LdapCtxFactory";
    private static final int MAX_VALUES_PER_ATTRIBUTE = 50;
    private static final int MAX_ATTRIBUTE_LENGTH = 4096;
    private static final Set<String> SENSITIVE_ATTRIBUTES = Set.of(
            "userpassword", "unicodepwd", "userpkcs12", "userparameters");
    private static final HostnameVerifier HOSTNAME_VERIFIER =
            HttpsURLConnection.getDefaultHostnameVerifier();

    @Override
    public LdapUser authenticate(LdapSettings settings, String username, char[] password) {
        if (username == null || username.isBlank() || password == null || password.length == 0) {
            throw new LdapAuthenticationException();
        }
        String credential = new String(password);
        try {
            if (settings.userDnPattern() != null) {
                String dn = settings.userDnPattern().replace(
                        "{username}", escapeDn(username));
                LdapContext context = connect(settings, dn, credential);
                try {
                    return new LdapUser(dn, readAttributes(context, dn, settings));
                } finally {
                    closeQuietly(context);
                }
            }

            String filter = settings.userFilter().replace(
                    "{username}", escapeFilter(username));
            SearchResult result;
            LdapContext searchContext = null;
            try {
                searchContext = connect(settings, settings.bindDn(), settings.bindPassword());
                result = searchOne(searchContext, settings, filter);
            } catch (AuthenticationException exception) {
                // 服务账号不可用属于配置/可用性问题，不能伪装成用户密码错误。
                throw new LdapUnavailableException(exception);
            } finally {
                closeQuietly(searchContext);
            }

            String userDn = result.getNameInNamespace();
            Map<String, List<String>> attributes = attributes(result.getAttributes());
            LdapContext userContext = connect(settings, userDn, credential);
            try {
                // 绑定成功即可确认凭据；属性优先使用服务账号检索到的完整条目。
                if (attributes.isEmpty()) {
                    attributes = readAttributes(userContext, userDn, settings);
                }
            } finally {
                closeQuietly(userContext);
            }
            return new LdapUser(userDn, attributes);
        } catch (AuthenticationException exception) {
            throw new LdapAuthenticationException();
        } catch (NamingException exception) {
            throw new LdapUnavailableException(exception);
        } finally {
            credential = null;
            java.util.Arrays.fill(password, '\0');
        }
    }

    private LdapContext connect(LdapSettings settings, String principal, String credentials)
            throws NamingException {
        Hashtable<String, Object> environment = environment(settings);
        environment.put(Context.SECURITY_AUTHENTICATION, "simple");
        environment.put(Context.SECURITY_PRINCIPAL, principal);
        environment.put(Context.SECURITY_CREDENTIALS, credentials);

        if ("ldaps".equalsIgnoreCase(settings.endpoint().getScheme())) {
            environment.put(Context.SECURITY_PROTOCOL, "ssl");
            environment.put("java.naming.ldap.factory.socket",
                    HostnameVerifyingSocketFactory.class.getName());
            return HostnameVerifyingSocketFactory.withHost(
                    settings.endpoint().getHost(), () -> new InitialLdapContext(environment, null));
        }

        if (settings.startTls()) {
            environment.put(Context.SECURITY_AUTHENTICATION, "none");
            InitialLdapContext context = new InitialLdapContext(environment, null);
            try {
                StartTlsResponse tls = (StartTlsResponse) context.extendedOperation(
                        new StartTlsRequest());
                tls.setHostnameVerifier((hostname, session) ->
                        HOSTNAME_VERIFIER.verify(settings.endpoint().getHost(), session));
                tls.negotiate();
                context.addToEnvironment(Context.SECURITY_AUTHENTICATION, "simple");
                context.addToEnvironment(Context.SECURITY_PRINCIPAL, principal);
                context.addToEnvironment(Context.SECURITY_CREDENTIALS, credentials);
                context.reconnect(null);
                return context;
            } catch (IOException exception) {
                closeQuietly(context);
                NamingException failure = new NamingException("LDAP StartTLS handshake failed");
                failure.setRootCause(exception);
                throw failure;
            } catch (NamingException exception) {
                closeQuietly(context);
                throw exception;
            }
        }

        return new InitialLdapContext(environment, null);
    }

    private Hashtable<String, Object> environment(LdapSettings settings) {
        Hashtable<String, Object> environment = new Hashtable<>();
        environment.put(Context.INITIAL_CONTEXT_FACTORY, LDAP_CTX_FACTORY);
        environment.put(Context.PROVIDER_URL, settings.endpoint().toString());
        environment.put(Context.REFERRAL, "ignore");
        environment.put("com.sun.jndi.ldap.connect.timeout",
                String.valueOf(settings.connectTimeoutMs()));
        environment.put("com.sun.jndi.ldap.read.timeout",
                String.valueOf(settings.readTimeoutMs()));
        environment.put("com.sun.jndi.ldap.connect.pool", "false");
        return environment;
    }

    private SearchResult searchOne(
            LdapContext context, LdapSettings settings, String filter) throws NamingException {
        SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        controls.setCountLimit(2);
        controls.setTimeLimit(settings.readTimeoutMs());
        controls.setReturningAttributes(settings.returningAttributes().toArray(String[]::new));

        NamingEnumeration<SearchResult> results = null;
        try {
            results = context.search(settings.userBaseDn(), filter, controls);
            if (!results.hasMore()) {
                throw new LdapAuthenticationException();
            }
            SearchResult result = results.next();
            if (results.hasMore()) {
                // 用户名不唯一时不猜测身份，统一按认证失败处理，避免账号枚举。
                throw new LdapAuthenticationException();
            }
            return result;
        } catch (SizeLimitExceededException exception) {
            throw new LdapAuthenticationException();
        } finally {
            if (results != null) {
                try {
                    results.close();
                } catch (NamingException ignored) {
                    // 关闭异常不改变认证结果。
                }
            }
        }
    }

    private Map<String, List<String>> readAttributes(
            LdapContext context, String dn, LdapSettings settings) throws NamingException {
        Attributes found = context.getAttributes(
                dn, settings.returningAttributes().toArray(String[]::new));
        return attributes(found);
    }

    private Map<String, List<String>> attributes(Attributes source) throws NamingException {
        Map<String, List<String>> result = new LinkedHashMap<>();
        NamingEnumeration<? extends Attribute> all = source.getAll();
        try {
            while (all.hasMore()) {
                Attribute attribute = all.next();
                String id = attribute.getID();
                if (id == null || SENSITIVE_ATTRIBUTES.contains(id.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                List<String> values = new ArrayList<>();
                NamingEnumeration<?> enumeration = attribute.getAll();
                try {
                    while (enumeration.hasMore() && values.size() < MAX_VALUES_PER_ATTRIBUTE) {
                        String value = text(enumeration.next());
                        if (value != null && !value.isBlank()) {
                            values.add(truncate(value));
                        }
                    }
                } finally {
                    closeQuietly(enumeration);
                }
                if (!values.isEmpty()) {
                    result.put(id, List.copyOf(values));
                }
            }
        } finally {
            closeQuietly(all);
        }
        return result;
    }

    private String text(Object value) {
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof byte[] bytes) {
            return hex(bytes);
        }
        if (value == null) {
            return null;
        }
        return String.valueOf(value);
    }

    private String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            builder.append(Character.forDigit((value >> 4) & 0x0f, 16));
            builder.append(Character.forDigit(value & 0x0f, 16));
        }
        return builder.toString();
    }

    private String truncate(String value) {
        return value.length() <= MAX_ATTRIBUTE_LENGTH
                ? value : value.substring(0, MAX_ATTRIBUTE_LENGTH);
    }

    /**
     * RFC 4515 过滤器转义。用户名中的 *、括号和 NUL 不能改变检索范围。
     */
    static String escapeFilter(String value) {
        StringBuilder escaped = new StringBuilder(value.length() + 16);
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '\\' -> escaped.append("\\5c");
                case '*' -> escaped.append("\\2a");
                case '(' -> escaped.append("\\28");
                case ')' -> escaped.append("\\29");
                case '\0' -> escaped.append("\\00");
                default -> {
                    if (character < 0x20 || character == 0x7f) {
                        escaped.append('\\').append(String.format("%02x", (int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.toString();
    }

    /**
     * RFC 4514 DN 转义，避免用户名注入额外的 RDN。
     */
    static String escapeDn(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder escaped = new StringBuilder(value.length() + 16);
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            boolean edgeSpace = character == ' '
                    && (index == 0 || index == value.length() - 1);
            boolean leadingHash = character == '#' && index == 0;
            if (edgeSpace || leadingHash || ",+\"\\<>;=".indexOf(character) >= 0) {
                escaped.append('\\');
            }
            if (character < 0x20 || character == 0x7f) {
                escaped.append(String.format("\\%02x", (int) character));
            } else {
                escaped.append(character);
            }
        }
        return escaped.toString();
    }

    private static void closeQuietly(LdapContext context) {
        if (context == null) {
            return;
        }
        try {
            context.close();
        } catch (NamingException ignored) {
            // 资源关闭失败不改变认证结果。
        }
    }

    private static void closeQuietly(NamingEnumeration<?> enumeration) {
        if (enumeration == null) {
            return;
        }
        try {
            enumeration.close();
        } catch (NamingException ignored) {
            // 资源关闭失败不改变认证结果。
        }
    }

    @FunctionalInterface
    private interface NamingSupplier<T> {
        T get() throws NamingException;
    }

    /**
     * JNDI 的 LDAPS 默认不校验主机名。通过线程内的期望主机名包装 socket
     * 工厂，在 TLS 握手中启用 HTTPS 端点识别，失败即拒绝连接。
     */
    public static final class HostnameVerifyingSocketFactory extends SSLSocketFactory {

        private static final ThreadLocal<String> EXPECTED_HOST = new ThreadLocal<>();
        private static final SSLSocketFactory DELEGATE =
                (SSLSocketFactory) SSLSocketFactory.getDefault();

        static <T> T withHost(String host, NamingSupplier<T> supplier) throws NamingException {
            EXPECTED_HOST.set(normalizeHost(host));
            try {
                return supplier.get();
            } finally {
                EXPECTED_HOST.remove();
            }
        }

        private static String normalizeHost(String host) {
            if (host == null || host.isBlank()) {
                throw new LdapConfigurationException("LDAP 地址缺少主机名。");
            }
            String normalized = host.trim().toLowerCase(Locale.ROOT);
            if (normalized.startsWith("[") && normalized.endsWith("]")) {
                normalized = normalized.substring(1, normalized.length() - 1);
            }
            return normalized;
        }

        private static SSLSocket configure(SSLSocket socket) {
            String host = EXPECTED_HOST.get();
            if (host == null) {
                throw new IllegalStateException("LDAP hostname verification context missing");
            }
            SSLParameters parameters = socket.getSSLParameters();
            parameters.setEndpointIdentificationAlgorithm("HTTPS");
            socket.setSSLParameters(parameters);
            return socket;
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return DELEGATE.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return DELEGATE.getSupportedCipherSuites();
        }

        @Override
        public Socket createSocket(Socket socket, String host, int port, boolean autoClose)
                throws IOException {
            return configure((SSLSocket) DELEGATE.createSocket(socket, host, port, autoClose));
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return configure((SSLSocket) DELEGATE.createSocket(host, port));
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort)
                throws IOException {
            return configure((SSLSocket) DELEGATE.createSocket(host, port, localHost, localPort));
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return configure((SSLSocket) DELEGATE.createSocket(host, port));
        }

        @Override
        public Socket createSocket(InetAddress address, int port,
                                   InetAddress localAddress, int localPort) throws IOException {
            return configure((SSLSocket) DELEGATE.createSocket(
                    address, port, localAddress, localPort));
        }
    }
}