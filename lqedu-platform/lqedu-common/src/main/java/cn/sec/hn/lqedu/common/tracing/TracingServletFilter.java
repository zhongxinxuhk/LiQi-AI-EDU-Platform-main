package cn.sec.hn.lqedu.common.tracing;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一服务端链路追踪过滤器（ACR-31）：
 * 1) 解析或生成 W3C traceparent，为本服务分配独立 spanId 并保留 parentSpanId；
 * 2) 将本服务 traceparent 写入请求包装器与响应头（使网关转发天然携带父子链路）；
 * 3) 请求结束时导出标准 OTLP SERVER Span（含 service.name / http.method / http.route / status）。
 */
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class TracingServletFilter extends OncePerRequestFilter {

    private final OtlpSpanExporter exporter;

    public TracingServletFilter(OtlpSpanExporter exporter) {
        this.exporter = exporter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri != null && uri.startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String incomingTraceparent = request.getHeader(TraceContext.TRACEPARENT_HEADER);
        String incomingReqId = request.getHeader(TraceContext.REQUEST_ID_HEADER);
        TraceContext ctx = TraceContext.fromIncoming(incomingTraceparent, incomingReqId);

        response.setHeader(TraceContext.TRACEPARENT_HEADER, ctx.toTraceparent());
        response.setHeader(TraceContext.REQUEST_ID_HEADER, ctx.requestId());

        long startNano = nowUnixNano();
        int status = 200;
        try (TraceContext.Scope ignored = TraceContext.openScope(ctx)) {
            chain.doFilter(new TraceHeaderRequestWrapper(request, ctx), response);
            status = response.getStatus();
        } catch (Throwable ex) {
            status = 500;
            throw ex;
        } finally {
            long endNano = Math.max(startNano + 1, nowUnixNano());
            String method = request.getMethod() == null ? "HTTP" : request.getMethod();
            String path = request.getRequestURI() == null ? "/" : request.getRequestURI();
            Map<String, String> attrs = new LinkedHashMap<>();
            attrs.put("http.request.method", method);
            attrs.put("url.path", path);
            attrs.put("http.response.status_code", String.valueOf(status));
            attrs.put("lqedu.request_id", ctx.requestId());
            exporter.export(new OtlpSpanExporter.SpanRecord(
                    exporter.serviceName(),
                    ctx.traceId(),
                    ctx.spanId(),
                    ctx.parentSpanId(),
                    method + " " + path,
                    2, // SPAN_KIND_SERVER
                    startNano,
                    endNano,
                    status,
                    attrs));
        }
    }

    private static long nowUnixNano() {
        Instant now = Instant.now();
        return now.getEpochSecond() * 1_000_000_000L + now.getNano();
    }

    private static final class TraceHeaderRequestWrapper extends HttpServletRequestWrapper {
        private final TraceContext ctx;

        TraceHeaderRequestWrapper(HttpServletRequest request, TraceContext ctx) {
            super(request);
            this.ctx = ctx;
        }

        @Override
        public String getHeader(String name) {
            if (TraceContext.TRACEPARENT_HEADER.equalsIgnoreCase(name)) {
                return ctx.toTraceparent();
            }
            if (TraceContext.REQUEST_ID_HEADER.equalsIgnoreCase(name)) {
                return ctx.requestId();
            }
            return super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            if (TraceContext.TRACEPARENT_HEADER.equalsIgnoreCase(name)) {
                return Collections.enumeration(List.of(ctx.toTraceparent()));
            }
            if (TraceContext.REQUEST_ID_HEADER.equalsIgnoreCase(name)) {
                return Collections.enumeration(List.of(ctx.requestId()));
            }
            return super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            List<String> names = Collections.list(super.getHeaderNames());
            if (names.stream().noneMatch(TraceContext.TRACEPARENT_HEADER::equalsIgnoreCase)) {
                names.add(TraceContext.TRACEPARENT_HEADER);
            }
            if (names.stream().noneMatch(TraceContext.REQUEST_ID_HEADER::equalsIgnoreCase)) {
                names.add(TraceContext.REQUEST_ID_HEADER);
            }
            return Collections.enumeration(names);
        }
    }
}
