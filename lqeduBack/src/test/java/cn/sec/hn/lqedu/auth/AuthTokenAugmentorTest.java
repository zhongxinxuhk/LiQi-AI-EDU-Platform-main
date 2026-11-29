package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IdentityResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.mock.http.MockHttpOutputMessage;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;

class AuthTokenAugmentorTest {
    @Test
    void mvcSerializesIdentityAndTokensWithTheFlatBffContract() throws Exception {
        UUID userId = UUID.randomUUID();
        var identity = new IdentityResponse(userId, "teacher", List.of(AuthRole.teacher),
                List.of(), null, "ACTIVE", false, true);
        var tokenService = new AuthTokenService("auth-response-test-key-0123456789abcdef",
                1800, 604800, new ObjectMapper());
        var augmentor = new AuthTokenAugmentor(tokenService);
        var mvcMapper = JsonMapper.builder().build();
        var converter = new JacksonJsonHttpMessageConverter(mvcMapper);
        var output = new MockHttpOutputMessage();

        converter.write(augmentor.withAuthTokens(identity, "test-device"), APPLICATION_JSON, output);

        var json = mvcMapper.readTree(output.getBodyAsBytes());
        assertThat(json.path("userId").asString()).isEqualTo(userId.toString());
        assertThat(json.path("roles").path(0).asString()).isEqualTo("teacher");
        assertThat(json.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(json.path("passwordConfigured").asBoolean()).isTrue();
        assertThat(json.has("identity")).isFalse();
        assertThat(json.path("authTokens").path("accessToken").asString()).isNotBlank();
        assertThat(json.path("authTokens").path("refreshToken").asString()).isNotBlank();
    }
}
