package cn.sec.hn.lqedu.common.tracing;

import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * 出站 RestClient 链路透传拦截器：自动注入当前线程的 W3C traceparent 与 X-Request-Id（ACR-31）。
 */
public final class TracePropagationInterceptor implements ClientHttpRequestInterceptor {

    public static final TracePropagationInterceptor INSTANCE = new TracePropagationInterceptor();

    private TracePropagationInterceptor() {
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        TraceContext.applyOutboundHeaders(request.getHeaders());
        return execution.execute(request, body);
    }
}
