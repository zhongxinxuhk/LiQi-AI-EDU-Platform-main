package cn.sec.hn.lqedu.common.tracing;

import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * W3C Trace Context（traceparent）上下文载体与 ThreadLocal/MDC 传播工具（ACR-31 / TD §11.4）。
 */
public final class TraceContext {

    public static final String TRACEPARENT_HEADER = "traceparent";
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern TRACEPARENT_PATTERN = Pattern.compile(
            "^00-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})$");
    private static final ThreadLocal<TraceContext> CURRENT = new ThreadLocal<>();

    private final String traceId;
    private final String spanId;
    private final String parentSpanId;
    private final String flags;
    private final String requestId;

    public TraceContext(String traceId, String spanId, String parentSpanId,
                        String flags, String requestId) {
        this.traceId = traceId;
        this.spanId = spanId;
        this.parentSpanId = parentSpanId;
        this.flags = (flags == null || flags.isBlank()) ? "01" : flags;
        this.requestId = (requestId == null || requestId.isBlank())
                ? UUID.randomUUID().toString() : requestId;
    }

    public String traceId() {
        return traceId;
    }

    public String spanId() {
        return spanId;
    }

    public String parentSpanId() {
        return parentSpanId;
    }

    public String flags() {
        return flags;
    }

    public String requestId() {
        return requestId;
    }

    public String toTraceparent() {
        return "00-" + traceId + "-" + spanId + "-" + flags;
    }

    public static TraceContext current() {
        return CURRENT.get();
    }

    public static String currentTraceparent() {
        TraceContext ctx = CURRENT.get();
        return ctx == null ? null : ctx.toTraceparent();
    }

    public static TraceContext fromIncoming(String incomingTraceparent, String incomingRequestId) {
        String reqId = (incomingRequestId == null || incomingRequestId.isBlank())
                ? UUID.randomUUID().toString() : incomingRequestId.trim();
        if (incomingTraceparent != null && !incomingTraceparent.isBlank()) {
            Matcher m = TRACEPARENT_PATTERN.matcher(incomingTraceparent.trim().toLowerCase());
            if (m.matches() && !isAllZeros(m.group(1)) && !isAllZeros(m.group(2))) {
                return new TraceContext(m.group(1), randomHex(8), m.group(2), m.group(3), reqId);
            }
        }
        return new TraceContext(randomHex(16), randomHex(8), null, "01", reqId);
    }

    public static Scope openScope(TraceContext context) {
        TraceContext previous = CURRENT.get();
        String prevTrace = MDC.get("traceId");
        String prevSpan = MDC.get("spanId");
        String prevReq = MDC.get("requestId");
        CURRENT.set(context);
        MDC.put("traceId", context.traceId);
        MDC.put("spanId", context.spanId);
        MDC.put("requestId", context.requestId);
        return () -> {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
            restoreMdc("traceId", prevTrace);
            restoreMdc("spanId", prevSpan);
            restoreMdc("requestId", prevReq);
        };
    }

    public static void applyOutboundHeaders(HttpHeaders headers) {
        TraceContext ctx = CURRENT.get();
        if (ctx == null || headers == null) {
            return;
        }
        if (!headers.containsHeader(TRACEPARENT_HEADER)) {
            headers.set(TRACEPARENT_HEADER, ctx.toTraceparent());
        }
        if (!headers.containsHeader(REQUEST_ID_HEADER)) {
            headers.set(REQUEST_ID_HEADER, ctx.requestId());
        }
    }

    public static String randomHex(int byteLength) {
        byte[] bytes = new byte[byteLength];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static boolean isAllZeros(String hex) {
        for (int i = 0; i < hex.length(); i++) {
            if (hex.charAt(i) != '0') {
                return false;
            }
        }
        return true;
    }

    private static void restoreMdc(String key, String previous) {
        if (previous == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, previous);
        }
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
