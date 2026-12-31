package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 对象存储（S3/MinIO）实验模板上传、对象浏览与预签名下载（TD §5.4 / ACR-13 / UI-10a）。
 */
@RestController
@RequestMapping("/api/v1/storage/{infraId}/objects")
public class StorageObjectController {

    public record PresignRequest(String key, Integer expiryMinutes) {
    }

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final AuditService audit;
    private final ObjectMapper json = new ObjectMapper();

    public StorageObjectController(JdbcTemplate jdbc, SecretCodec secrets, AuditService audit) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.audit = audit;
    }

    @GetMapping
    public Map<String, Object> list(@PathVariable String infraId,
                                    @RequestParam(defaultValue = "templates/") String prefix) {
        S3Config cfg = loadS3(infraId);
        try (S3Client client = buildClient(cfg)) {
            ListObjectsV2Request req = ListObjectsV2Request.builder()
                    .bucket(cfg.bucket())
                    .prefix(prefix == null ? "" : prefix)
                    .maxKeys(200)
                    .build();
            List<Map<String, Object>> objects = client.listObjectsV2(req).contents().stream()
                    .map(this::toObjectMap)
                    .toList();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("infraId", infraId);
            out.put("bucket", cfg.bucket());
            out.put("region", cfg.region());
            out.put("prefix", prefix);
            out.put("objects", objects);
            return out;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "列出 S3 对象失败：" + e.getMessage());
        }
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> upload(@PathVariable String infraId,
                                      @RequestParam("file") MultipartFile file,
                                      @RequestParam(required = false) String labId,
                                      @RequestParam(required = false) String version,
                                      @RequestParam(required = false) String prefix,
                                      HttpServletRequest http) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "上传文件不能为空");
        }
        S3Config cfg = loadS3(infraId);
        String safeFile = sanitizeSegment(file.getOriginalFilename() == null ? "template.zip" : file.getOriginalFilename());
        String key;
        if (labId != null && !labId.isBlank()) {
            String ver = (version == null || version.isBlank()) ? "v1" : sanitizeSegment(version);
            key = "templates/" + sanitizeSegment(labId) + "/" + ver + "/" + safeFile;
        } else {
            String p = (prefix == null || prefix.isBlank()) ? "templates/" : prefix.strip();
            if (!p.endsWith("/")) {
                p = p + "/";
            }
            key = p + safeFile;
        }

        try (S3Client client = buildClient(cfg)) {
            PutObjectRequest putReq = PutObjectRequest.builder()
                    .bucket(cfg.bucket())
                    .key(key)
                    .contentType(file.getContentType() == null ? "application/octet-stream" : file.getContentType())
                    .build();
            client.putObject(putReq, software.amazon.awssdk.core.sync.RequestBody.fromBytes(file.getBytes()));
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "上传到 S3 失败：" + e.getMessage());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("bucket", cfg.bucket());
        result.put("key", key);
        result.put("size", file.getSize());
        result.put("contentType", file.getContentType());
        audit.record(http, "STORAGE_OBJECT_UPLOAD", "STORAGE", infraId, null, result);
        return result;
    }

    @PostMapping("/presign")
    public Map<String, Object> presign(@PathVariable String infraId,
                                       @RequestBody PresignRequest request) {
        if (request == null || request.key() == null || request.key().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "对象 Key 不能为空");
        }
        S3Config cfg = loadS3(infraId);
        int minutes = request.expiryMinutes() == null ? 15 : Math.max(1, Math.min(request.expiryMinutes(), 1440));
        try (S3Presigner presigner = buildPresigner(cfg)) {
            GetObjectPresignRequest presignReq = GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofMinutes(minutes))
                    .getObjectRequest(GetObjectRequest.builder()
                            .bucket(cfg.bucket())
                            .key(request.key().strip())
                            .build())
                    .build();
            String url = presigner.presignGetObject(presignReq).url().toString();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("bucket", cfg.bucket());
            out.put("key", request.key().strip());
            out.put("expiryMinutes", minutes);
            out.put("url", url);
            return out;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "生成预签名下载链接失败：" + e.getMessage());
        }
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String infraId,
                       @RequestParam String key,
                       HttpServletRequest http) {
        if (key == null || key.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "对象 Key 不能为空");
        }
        S3Config cfg = loadS3(infraId);
        try (S3Client client = buildClient(cfg)) {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(cfg.bucket())
                    .key(key.strip())
                    .build());
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "删除 S3 对象失败：" + e.getMessage());
        }
        audit.record(http, "STORAGE_OBJECT_DELETE", "STORAGE", infraId,
                Map.of("bucket", cfg.bucket(), "key", key.strip()), null);
    }

    private S3Config loadS3(String infraId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_infra WHERE id = ? AND kind = 'S3'", infraId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "S3 对象存储配置不存在");
        }
        Map<String, Object> row = rows.get(0);
        String accessKey = (String) row.get("username");
        String cipher = (String) row.get("secret_cipher");
        String secretKey = cipher == null ? null : secrets.decrypt(cipher);
        if (accessKey == null || accessKey.isBlank() || secretKey == null || secretKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "S3 缺少 Access Key 或 Secret Key");
        }
        String endpoint = normalizeEndpoint(String.valueOf(row.get("endpoint")));
        String bucket = param((String) row.get("params_json"), "bucket", "lqedu-artifacts");
        String region = param((String) row.get("params_json"), "region", "us-east-1");
        return new S3Config(URI.create(endpoint), bucket, region, accessKey, secretKey);
    }

    private S3Client buildClient(S3Config cfg) {
        return S3Client.builder()
                .endpointOverride(cfg.endpoint())
                .region(Region.of(cfg.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(cfg.accessKey(), cfg.secretKey())))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .overrideConfiguration(ClientOverrideConfiguration.builder()
                        .apiCallTimeout(Duration.ofSeconds(10))
                        .apiCallAttemptTimeout(Duration.ofSeconds(6))
                        .build())
                .build();
    }

    private S3Presigner buildPresigner(S3Config cfg) {
        return S3Presigner.builder()
                .endpointOverride(cfg.endpoint())
                .region(Region.of(cfg.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(cfg.accessKey(), cfg.secretKey())))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
    }

    private Map<String, Object> toObjectMap(S3Object obj) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", obj.key());
        m.put("size", obj.size());
        m.put("lastModified", obj.lastModified() == null ? null : obj.lastModified().toString());
        m.put("etag", obj.eTag());
        return m;
    }

    private String normalizeEndpoint(String endpoint) {
        String v = endpoint == null ? "" : endpoint.strip();
        if (!v.contains("://")) {
            v = "https://" + v;
        }
        return v;
    }

    private String param(String paramsJson, String key, String fallback) {
        if (paramsJson == null || paramsJson.isBlank()) {
            return fallback;
        }
        try {
            JsonNode node = json.readTree(paramsJson).get(key);
            return node == null || node.isNull() || node.asText().isBlank() ? fallback : node.asText().strip();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private String sanitizeSegment(String value) {
        return value.strip().replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private record S3Config(URI endpoint, String bucket, String region, String accessKey, String secretKey) {
    }
}
