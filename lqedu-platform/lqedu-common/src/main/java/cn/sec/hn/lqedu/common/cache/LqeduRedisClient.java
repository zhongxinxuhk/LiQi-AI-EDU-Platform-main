package cn.sec.hn.lqedu.common.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * 全平台共享的零依赖原生 RESP2 Redis 客户端（LQEDU-STD-MW-001）：
 * - 支持 AUTH / PING / GET / SETEX / DEL / INCR+PEXPIRE；
 * - 强制短超时（250ms）与优雅降级（Redis 瞬时不可达返回 empty/false，绝不阻塞或雪崩业务主链路）。
 */
public class LqeduRedisClient {

    private static final Logger log = LoggerFactory.getLogger(LqeduRedisClient.class);

    private final boolean enabled;
    private final String host;
    private final int port;
    private final String password;
    private final int timeoutMs;

    public LqeduRedisClient(boolean enabled, String host, int port, String password, int timeoutMs) {
        this.enabled = enabled;
        this.host = (host == null || host.isBlank()) ? "127.0.0.1" : host.trim();
        this.port = port <= 0 ? 6379 : port;
        this.password = password == null ? "" : password;
        this.timeoutMs = Math.max(50, Math.min(timeoutMs, 3000));
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean ping() {
        if (!enabled) return false;
        try (Socket s = openSocket()) {
            OutputStream out = s.getOutputStream();
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            if (!authenticateIfNeeded(out, in)) return false;
            writeResp(out, "PING");
            String line = readLine(in);
            return line != null && line.startsWith("+PONG");
        } catch (Exception ex) {
            return false;
        }
    }

    public Optional<String> get(String key) {
        if (!enabled || key == null || key.isBlank()) return Optional.empty();
        try (Socket s = openSocket()) {
            OutputStream out = s.getOutputStream();
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            if (!authenticateIfNeeded(out, in)) return Optional.empty();
            writeResp(out, "GET", key);
            String header = readLine(in);
            if (header == null || !header.startsWith("$")) return Optional.empty();
            int len = Integer.parseInt(header.substring(1).trim());
            if (len < 0) return Optional.empty();
            byte[] buf = readExact(in, len);
            readLine(in); // trailing CRLF
            return Optional.of(new String(buf, StandardCharsets.UTF_8));
        } catch (Exception ex) {
            log.debug("Redis GET 降级跳过 key={}: {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    public boolean setEx(String key, int ttlSeconds, String value) {
        if (!enabled || key == null || key.isBlank() || value == null) return false;
        int safeTtl = Math.max(1, ttlSeconds);
        try (Socket s = openSocket()) {
            OutputStream out = s.getOutputStream();
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            if (!authenticateIfNeeded(out, in)) return false;
            writeResp(out, "SETEX", key, String.valueOf(safeTtl), value);
            String resp = readLine(in);
            return resp != null && resp.startsWith("+OK");
        } catch (Exception ex) {
            log.debug("Redis SETEX 降级跳过 key={}: {}", key, ex.getMessage());
            return false;
        }
    }

    public boolean delete(String key) {
        if (!enabled || key == null || key.isBlank()) return false;
        try (Socket s = openSocket()) {
            OutputStream out = s.getOutputStream();
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            if (!authenticateIfNeeded(out, in)) return false;
            writeResp(out, "DEL", key);
            String resp = readLine(in);
            return resp != null && resp.startsWith(":");
        } catch (Exception ex) {
            log.debug("Redis DEL 降级跳过 key={}: {}", key, ex.getMessage());
            return false;
        }
    }

    public Long incrementWithExpire(String key, long ttlMillis) {
        if (!enabled || key == null || key.isBlank()) return null;
        try (Socket s = openSocket()) {
            OutputStream out = s.getOutputStream();
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            if (!authenticateIfNeeded(out, in)) return null;
            writeResp(out, "INCR", key);
            String incrResp = readLine(in);
            if (incrResp == null || !incrResp.startsWith(":")) return null;
            long count = Long.parseLong(incrResp.substring(1).trim());
            if (count == 1L && ttlMillis > 0) {
                writeResp(out, "PEXPIRE", key, String.valueOf(ttlMillis));
                readLine(in);
            }
            return count;
        } catch (Exception ex) {
            log.debug("Redis INCR 降级跳过 key={}: {}", key, ex.getMessage());
            return null;
        }
    }

    private Socket openSocket() throws IOException {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), timeoutMs);
        socket.setSoTimeout(timeoutMs);
        return socket;
    }

    private boolean authenticateIfNeeded(OutputStream out, InputStream in) throws IOException {
        if (password.isEmpty()) return true;
        writeResp(out, "AUTH", password);
        String resp = readLine(in);
        return resp != null && resp.startsWith("+");
    }

    private static void writeResp(OutputStream out, String... args) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        buf.write(("*" + args.length + "\r\n").getBytes(StandardCharsets.US_ASCII));
        for (String arg : args) {
            byte[] bytes = arg.getBytes(StandardCharsets.UTF_8);
            buf.write(("$" + bytes.length + "\r\n").getBytes(StandardCharsets.US_ASCII));
            buf.write(bytes);
            buf.write("\r\n".getBytes(StandardCharsets.US_ASCII));
        }
        out.write(buf.toByteArray());
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int prev = -1;
        int cur;
        while ((cur = in.read()) != -1) {
            if (prev == '\r' && cur == '\n') {
                byte[] bytes = baos.toByteArray();
                return new String(bytes, 0, bytes.length - 1, StandardCharsets.UTF_8);
            }
            baos.write(cur);
            prev = cur;
        }
        return baos.size() == 0 ? null : baos.toString(StandardCharsets.UTF_8);
    }

    private static byte[] readExact(InputStream in, int length) throws IOException {
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(data, offset, length - offset);
            if (n == -1) throw new IOException("Unexpected EOF from Redis");
            offset += n;
        }
        return data;
    }
}
