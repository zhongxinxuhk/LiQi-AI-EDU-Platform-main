package cn.sec.hn.lqedu.infrastructure.middleware;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.ConnectionFactory;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import javax.net.ssl.SSLSocketFactory;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

/**
 * 基础设施协议级探测：Redis AUTH+PING、RabbitMQ AMQP 握手、S3 ListBuckets。
 *
 * <p>不能只判断 TCP 端口可达，必须使用登记凭据完成协议握手或一次最小 API 调用。
 * OpenStack/PVE 当前仍保留 TCP 探测，后续接入各自 API 后再替换。
 */
final class ProtocolProbe {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 5000;

    private ProtocolProbe() {
    }

    static String probe(String kind, String endpoint, String username, String secret, String paramsJson)
            throws Exception {
        return switch (kind == null ? "" : kind.toUpperCase(Locale.ROOT)) {
            case "REDIS" -> probeRedis(endpoint, username, secret);
            case "RABBITMQ" -> probeRabbit(endpoint, username, secret, paramsJson);
            case "S3" -> probeS3(endpoint, username, secret, paramsJson);
            default -> probeTcp(endpoint, kind);
        };
    }

    private static String probeRedis(String endpoint, String username, String secret) throws Exception {
        Endpoint target = parseEndpoint(endpoint, "REDIS", 6379);
        if (notBlank(username) && !notBlank(secret)) {
            throw new IllegalArgumentException("Redis 配置了用户名但缺少口令");
        }
        try (Socket socket = open(target)) {
            socket.setSoTimeout(READ_TIMEOUT_MS);
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            if (notBlank(secret)) {
                String[] auth = notBlank(username)
                        ? new String[]{"AUTH", username, secret}
                        : new String[]{"AUTH", secret};
                writeCommand(out, auth);
                expectSimpleReply(in, "AUTH");
            }
            writeCommand(out, "PING");
            String reply = readReply(in);
            if (!"PONG".equalsIgnoreCase(reply)) {
                throw new IllegalStateException("Redis PING 返回异常：" + reply);
            }
            return notBlank(secret) ? "Redis AUTH+PING 正常" : "Redis PING 正常";
        }
    }

    private static String probeRabbit(String endpoint, String username, String secret, String paramsJson)
            throws Exception {
        Endpoint target = parseEndpoint(endpoint, "RABBITMQ", 5672);
        if (!notBlank(username) || !notBlank(secret)) {
            throw new IllegalArgumentException("RabbitMQ 需要用户名和口令");
        }
        String uriVhost = target.path().isBlank() || "/".equals(target.path())
                ? null : URLDecoder.decode(target.path().replaceFirst("^/", ""), StandardCharsets.UTF_8);
        String vhost = param(paramsJson, "vhost", uriVhost == null ? "/" : uriVhost);

        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(target.host());
        factory.setPort(target.port());
        factory.setUsername(username);
        factory.setPassword(secret);
        factory.setVirtualHost(vhost);
        factory.setConnectionTimeout(CONNECT_TIMEOUT_MS);
        factory.setHandshakeTimeout(READ_TIMEOUT_MS);
        if (target.tls()) {
            factory.useSslProtocol();
        }
        try (com.rabbitmq.client.Connection connection =
                     factory.newConnection("lqedu-console-probe")) {
            connection.createChannel().close();
        }
        return "AMQP 握手正常 · vhost " + vhost;
    }

    private static String probeS3(String endpoint, String username, String secret, String paramsJson)
            throws Exception {
        if (!notBlank(username) || !notBlank(secret)) {
            throw new IllegalArgumentException("S3 需要 Access Key 和 Secret Key");
        }
        String region = param(paramsJson, "region", "us-east-1");
        URI endpointUri = s3Endpoint(endpoint);

        S3Client client = S3Client.builder()
                .endpointOverride(endpointUri)
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(username, secret)))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallTimeout(Duration.ofSeconds(8))
                        .apiCallAttemptTimeout(Duration.ofSeconds(5))
                        .build())
                .build();
        try {
            int buckets = client.listBuckets().buckets().size();
            return "S3 ListBuckets 正常 · " + buckets + " 个桶";
        } finally {
            client.close();
        }
    }

    private static String probeTcp(String endpoint, String kind) throws Exception {
        Endpoint target = parseEndpoint(endpoint, kind, defaultPort(kind));
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(target.host(), target.port()), CONNECT_TIMEOUT_MS);
        }
        return "TCP " + target.host() + ":" + target.port() + " 可达";
    }

    private static Socket open(Endpoint target) throws Exception {
        if (!target.tls()) {
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress(target.host(), target.port()), CONNECT_TIMEOUT_MS);
            return socket;
        }
        Socket socket = SSLSocketFactory.getDefault().createSocket();
        socket.connect(new InetSocketAddress(target.host(), target.port()), CONNECT_TIMEOUT_MS);
        return socket;
    }

    private static void writeCommand(OutputStream out, String... args) throws Exception {
        StringBuilder command = new StringBuilder("*").append(args.length).append("\r\n");
        for (String arg : args) {
            byte[] bytes = arg.getBytes(StandardCharsets.UTF_8);
            command.append('$').append(bytes.length).append("\r\n").append(arg).append("\r\n");
        }
        out.write(command.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static void expectSimpleReply(InputStream in, String command) throws Exception {
        String reply = readReply(in);
        if (!"OK".equalsIgnoreCase(reply)) {
            throw new IllegalStateException(command + " 返回异常：" + reply);
        }
    }

    private static String readReply(InputStream in) throws Exception {
        int marker = in.read();
        if (marker < 0) {
            throw new IllegalStateException("Redis 连接已关闭");
        }
        String line = readLine(in);
        if (marker == '-') {
            throw new IllegalStateException("Redis 返回错误：" + line);
        }
        if (marker != '+' && marker != ':') {
            throw new IllegalStateException("Redis 返回了不支持的响应类型");
        }
        return line;
    }

    private static String readLine(InputStream in) throws Exception {
        StringBuilder line = new StringBuilder();
        int previous = -1;
        int current;
        while ((current = in.read()) >= 0) {
            if (previous == '\r' && current == '\n') {
                line.setLength(line.length() - 1);
                return line.toString();
            }
            line.append((char) current);
            previous = current;
            if (line.length() > 4096) {
                throw new IllegalStateException("Redis 响应过长");
            }
        }
        throw new IllegalStateException("Redis 响应不完整");
    }

    private static Endpoint parseEndpoint(String endpoint, String kind, int fallbackPort) {
        if (!notBlank(endpoint)) {
            throw new IllegalArgumentException("无法解析中间件地址：空地址");
        }
        String value = endpoint.strip();
        URI uri = value.contains("://") ? URI.create(value) : URI.create("//" + value);
        String host = uri.getHost();
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort() > 0 ? uri.getPort()
                : ("amqps".equals(scheme) ? 5671 : defaultPort(kind));
        if (host == null || host.isBlank() || port <= 0) {
            throw new IllegalArgumentException("无法解析中间件地址：" + endpoint);
        }
        boolean tls = "rediss".equals(scheme) || "amqps".equals(scheme) || "https".equals(scheme)
                || "s3s".equals(scheme);
        return new Endpoint(host, port, tls, uri.getPath() == null ? "" : uri.getPath());
    }

    private static URI s3Endpoint(String endpoint) {
        if (!notBlank(endpoint)) {
            throw new IllegalArgumentException("S3 地址不能为空");
        }
        String value = endpoint.strip();
        if (!value.contains("://")) {
            value = "https://" + value;
        }
        URI uri = URI.create(value);
        if ("s3".equalsIgnoreCase(uri.getScheme())) {
            value = "https://" + value.substring("s3://".length());
            uri = URI.create(value);
        }
        if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("S3 地址必须使用 http/https：" + endpoint);
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("无法解析 S3 地址：" + endpoint);
        }
        return uri;
    }

    private static String param(String paramsJson, String key, String fallback) {
        if (!notBlank(paramsJson)) {
            return fallback;
        }
        try {
            JsonNode value = JSON.readTree(paramsJson).get(key);
            return value == null || value.isNull() || value.asText().isBlank()
                    ? fallback : value.asText().strip();
        } catch (Exception exception) {
            throw new IllegalArgumentException("扩展参数 JSON 不合法：" + exception.getMessage(), exception);
        }
    }

    private static int defaultPort(String kind) {
        return switch (kind == null ? "" : kind.toUpperCase(Locale.ROOT)) {
            case "RABBITMQ" -> 5672;
            case "S3" -> 443;
            default -> 6379;
        };
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private record Endpoint(String host, int port, boolean tls, String path) {
    }
}