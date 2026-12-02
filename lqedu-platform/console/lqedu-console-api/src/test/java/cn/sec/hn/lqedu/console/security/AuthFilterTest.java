package cn.sec.hn.lqedu.console.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 服务间只读接口的令牌边界 [TD-7.4.2]。
 */
class AuthFilterTest {

    @Test
    void rejectsInternalRequestWithoutToken() throws Exception {
        AuthFilter filter = new AuthFilter(null, "internal-test-token");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/internal/services/iam/datasources");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> called.set(true));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(called).isFalse();
    }

    @Test
    void acceptsInternalRequestWithMatchingToken() throws Exception {
        AuthFilter filter = new AuthFilter(null, "internal-test-token");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/internal/services/iam/datasources");
        request.addHeader("X-LQEdu-Internal-Token", "internal-test-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();
        FilterChain chain = (req, res) -> called.set(true);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(called).isTrue();
    }
}