package cn.sec.hn.lqedu.iam;

import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 用真实的内存 LDAP 目录验证 JNDI simple bind：服务账号检索、用户口令绑定、
 * 属性读取，以及过滤器注入不会扩大检索范围。
 */
class JndiLdapClientTest {

    private InMemoryDirectoryServer directory;
    private JndiLdapClient client;
    private LdapClient.LdapSettings settings;

    @BeforeEach
    void setUp() throws Exception {
        InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=com");
        config.addAdditionalBindCredentials(
                "cn=admin,dc=example,dc=com", "admin-secret");
        directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=com",
                "objectClass: top",
                "objectClass: domain",
                "dc: example");
        directory.add("dn: ou=people,dc=example,dc=com",
                "objectClass: top",
                "objectClass: organizationalUnit",
                "ou: people");
        directory.add("dn: cn=admin,dc=example,dc=com",
                "objectClass: top",
                "objectClass: person",
                "cn: admin",
                "sn: admin",
                "userPassword: admin-secret");
        directory.add("dn: uid=alice,ou=people,dc=example,dc=com",
                "objectClass: top",
                "objectClass: person",
                "objectClass: organizationalPerson",
                "objectClass: inetOrgPerson",
                "uid: alice",
                "cn: Alice Zhang",
                "sn: Zhang",
                "mail: alice@example.edu.cn",
                "employeeNumber: T10086",
                "title: teacher",
                "userPassword: alice-secret");
        directory.add("dn: uid=bob,ou=people,dc=example,dc=com",
                "objectClass: top",
                "objectClass: person",
                "objectClass: organizationalPerson",
                "objectClass: inetOrgPerson",
                "uid: bob",
                "cn: Bob Li",
                "sn: Li",
                "userPassword: bob-secret");
        directory.startListening();

        client = new JndiLdapClient();
        settings = new LdapClient.LdapSettings(
                URI.create("ldap://127.0.0.1:" + directory.getListenPort()),
                false,
                3000,
                5000,
                "cn=admin,dc=example,dc=com",
                "admin-secret",
                "ou=people,dc=example,dc=com",
                "(uid={username})",
                null,
                List.of("uid", "cn", "mail", "employeeNumber", "title"));
    }

    @AfterEach
    void tearDown() {
        if (directory != null) {
            directory.shutDown(true);
        }
    }

    @Test
    void bindsUserAfterSearchingWithServiceAccount() {
        LdapClient.LdapUser user = client.authenticate(
                settings, "alice", "alice-secret".toCharArray());

        assertThat(user.dn()).isEqualTo("uid=alice,ou=people,dc=example,dc=com");
        assertThat(user.attributes()).containsEntry("uid", List.of("alice"));
        assertThat(user.attributes()).containsEntry("mail", List.of("alice@example.edu.cn"));
    }

    @Test
    void rejectsWrongUserPassword() {
        assertThatThrownBy(() -> client.authenticate(
                settings, "alice", "wrong".toCharArray()))
                .isInstanceOf(LdapClient.LdapAuthenticationException.class);
    }

    @Test
    void filterInjectionDoesNotReturnAnotherUser() {
        assertThatThrownBy(() -> client.authenticate(
                settings, "*)(uid=*", "alice-secret".toCharArray()))
                .isInstanceOf(LdapClient.LdapAuthenticationException.class);
    }

    @Test
    void directDnPatternEscapesUsernameBeforeBinding() {
        LdapClient.LdapSettings direct = new LdapClient.LdapSettings(
                settings.endpoint(),
                false,
                3000,
                5000,
                null,
                null,
                null,
                "(uid={username})",
                "uid={username},ou=people,dc=example,dc=com",
                List.of("uid", "cn"));

        LdapClient.LdapUser user = client.authenticate(
                direct, "alice", "alice-secret".toCharArray());

        assertThat(user.dn()).isEqualTo("uid=alice,ou=people,dc=example,dc=com");
        assertThat(user.attributes()).containsKey("cn");
    }

    @Test
    void escapeFilterAndDnFollowRfcRules() {
        assertThat(JndiLdapClient.escapeFilter("a*(b)\\c\0"))
                .isEqualTo("a\\2a\\28b\\29\\5cc\\00");
        assertThat(JndiLdapClient.escapeDn(" a,b+c\"d\\e<f>g;h=i# "))
                .isEqualTo("\\ a\\,b\\+c\\\"d\\\\e\\<f\\>g\\;h\\=i#\\ ");
        assertThat(JndiLdapClient.escapeDn("#admin"))
                .isEqualTo("\\#admin");
    }
}