package cn.sec.hn.lqedu.console.docker;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 宿主机操作系统与容器运行时兼容性探测：
 * 官方兼容认证矩阵：
 * - Ubuntu (20.04 / 22.04 / 24.04)
 * - Debian (11 / 12)
 * - Rocky Linux (8 / 9)
 * - openEuler (22.03 LTS / 24.03 LTS，含 docker-engine / podman 兼容)
 * - 银河麒麟高级服务器操作系统 V11 / V10 SP3 (Kylin V11，含 x86_64 / aarch64 / loongarch64 与 KYSEC 检测)
 */
public final class HostOsCompatibility {

    public static final List<String> SUPPORTED_DISTROS = List.of(
            "Ubuntu", "Debian", "Rocky Linux", "openEuler", "银河麒麟 V11 (Kylin)"
    );

    private HostOsCompatibility() {
    }

    public static Map<String, Object> detectLocalHost() {
        return detectFromPaths(
                Path.of("/etc/os-release"),
                Path.of("/etc/kylin-release"),
                Path.of("/etc/openEuler-release"),
                Path.of("/sys/fs/cgroup/cgroup.controllers"),
                Path.of("/sys/fs/selinux/enforce"),
                Path.of("/sys/kernel/security/kysec/status"),
                System.getProperty("os.name", "unknown"),
                System.getProperty("os.arch", "unknown")
        );
    }

    static Map<String, Object> detectFromPaths(
            Path osReleasePath,
            Path kylinReleasePath,
            Path openEulerReleasePath,
            Path cgroupV2Marker,
            Path selinuxEnforcePath,
            Path kysecStatusPath,
            String jvmOsName,
            String jvmOsArch
    ) {
        String osReleaseText = readFileQuietly(osReleasePath);
        String kylinReleaseText = readFileQuietly(kylinReleasePath);
        String openEulerReleaseText = readFileQuietly(openEulerReleasePath);
        boolean cgroupV2 = Files.exists(cgroupV2Marker);
        String selinuxEnforce = readFileQuietly(selinuxEnforcePath);
        String kysecRaw = readFileQuietly(kysecStatusPath);

        return analyze(
                osReleaseText,
                kylinReleaseText,
                openEulerReleaseText,
                cgroupV2,
                selinuxEnforce,
                kysecRaw,
                jvmOsName,
                jvmOsArch
        );
    }

    public static Map<String, Object> analyze(
            String osReleaseText,
            String kylinReleaseText,
            String openEulerReleaseText,
            boolean cgroupV2,
            String selinuxEnforce,
            String kysecRaw,
            String jvmOsName,
            String jvmOsArch
    ) {
        Map<String, String> kv = parseKeyValues(osReleaseText);
        String rawId = kv.getOrDefault("ID", "").toLowerCase(Locale.ROOT);
        String rawIdLike = kv.getOrDefault("ID_LIKE", "").toLowerCase(Locale.ROOT);
        String prettyName = kv.getOrDefault("PRETTY_NAME", "").trim();
        String versionId = kv.getOrDefault("VERSION_ID", "").trim();

        String family;
        String displayName;
        boolean supported;

        String combined = (rawId + " " + rawIdLike + " " + prettyName + " " + kylinReleaseText + " " + openEulerReleaseText)
                .toLowerCase(Locale.ROOT);

        if (rawId.contains("kylin") || !kylinReleaseText.isBlank() || combined.contains("kylin")) {
            family = "kylin";
            displayName = !prettyName.isBlank()
                    ? prettyName
                    : (!kylinReleaseText.isBlank() ? kylinReleaseText.trim() : "银河麒麟 V11");
            supported = true;
        } else if (rawId.contains("openeuler") || !openEulerReleaseText.isBlank() || combined.contains("openeuler")) {
            family = "openeuler";
            displayName = !prettyName.isBlank()
                    ? prettyName
                    : (!openEulerReleaseText.isBlank() ? openEulerReleaseText.trim() : "openEuler");
            supported = true;
        } else if (rawId.equals("rocky") || combined.contains("rocky linux")) {
            family = "rocky";
            displayName = !prettyName.isBlank() ? prettyName : "Rocky Linux";
            supported = true;
        } else if (rawId.equals("ubuntu")) {
            family = "ubuntu";
            displayName = !prettyName.isBlank() ? prettyName : "Ubuntu";
            supported = true;
        } else if (rawId.equals("debian")) {
            family = "debian";
            displayName = !prettyName.isBlank() ? prettyName : "Debian";
            supported = true;
        } else if (jvmOsName != null && jvmOsName.toLowerCase(Locale.ROOT).contains("mac")) {
            family = "macos";
            displayName = jvmOsName + " (本地开发)";
            supported = false;
        } else {
            family = rawId.isBlank() ? "linux-other" : rawId;
            displayName = !prettyName.isBlank() ? prettyName : String.valueOf(jvmOsName);
            supported = false;
        }

        String arch = normalizeArch(jvmOsArch);
        String cgroupVersion = "macos".equals(family) ? "N/A" : (cgroupV2 ? "cgroup v2" : "cgroup v1");

        String selinuxMode;
        if ("1".equals(selinuxEnforce.trim())) {
            selinuxMode = "enforcing";
        } else if ("0".equals(selinuxEnforce.trim())) {
            selinuxMode = "permissive";
        } else {
            selinuxMode = "disabled";
        }

        String kysecStatus;
        if (kysecRaw.isBlank()) {
            kysecStatus = "kylin".equals(family) ? "unknown" : "not-present";
        } else {
            kysecStatus = kysecRaw.trim().toLowerCase(Locale.ROOT);
        }

        List<String> warnings = new ArrayList<>();
        List<String> recommendations = new ArrayList<>();

        if ("enforcing".equals(selinuxMode)) {
            warnings.add("检测到 SELinux 处于 Enforcing 模式，容器挂载目录或 Docker Socket 访问可能受限。");
            recommendations.add("执行 scripts/setup-host-docker-compat.sh --apply 配置 docker 组/ACL，或确认容器卷挂载已加 :Z 标签。");
        }
        if ("kylin".equals(family) && ("normal".equals(kysecStatus) || "enforcing".equals(kysecStatus))) {
            warnings.add("检测到银河麒麟 KYSEC 安全机制处于强制模式（" + kysecStatus + "），请确保 Java 基座进程已加入白名单或放行 Docker Socket 访问。");
            recommendations.add("可使用 kysec_set -n exectl -v verified /opt/lqedu-console/lqedu-console-api-0.1.0-exec.jar，或运行 scripts/setup-host-docker-compat.sh 排查。");
        }
        if ("openeuler".equals(family)) {
            recommendations.add("openEuler 支持 docker-engine（含 API v1.39+）与 podman.socket 兼容接口，基座将自动协商 API 版本。");
        }
        if ("aarch64".equals(arch) || "loongarch64".equals(arch)) {
            recommendations.add("当前宿主机为国产/非 x86 架构（" + arch + "），基座已采用纯 Java Unix Socket（零 JNI 依赖）直连 Docker，请确保业务镜像构建为对应架构。");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("osFamily", family);
        out.put("osName", displayName);
        out.put("osVersion", versionId);
        out.put("arch", arch);
        out.put("supported", supported);
        out.put("supportedDistros", SUPPORTED_DISTROS);
        out.put("cgroupVersion", cgroupVersion);
        out.put("selinuxMode", selinuxMode);
        out.put("kysecStatus", kysecStatus);
        out.put("zeroJniUnixSocket", true);
        out.put("warnings", warnings);
        out.put("recommendations", recommendations);
        return out;
    }

    private static String normalizeArch(String raw) {
        if (raw == null || raw.isBlank()) return "unknown";
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if ("amd64".equals(lower)) return "x86_64";
        if ("arm64".equals(lower)) return "aarch64";
        return lower;
    }

    private static Map<String, String> parseKeyValues(String content) {
        Map<String, String> map = new LinkedHashMap<>();
        if (content == null || content.isBlank()) {
            return map;
        }
        for (String line : content.split("\r?\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int idx = trimmed.indexOf('=');
            if (idx <= 0) continue;
            String k = trimmed.substring(0, idx).trim();
            String v = trimmed.substring(idx + 1).trim();
            if (v.length() >= 2 && ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'")))) {
                v = v.substring(1, v.length() - 1);
            }
            map.put(k, v);
        }
        return map;
    }

    private static String readFileQuietly(Path path) {
        if (path == null) return "";
        try {
            if (Files.isRegularFile(path) && Files.isReadable(path)) {
                return Files.readString(path, StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
        }
        return "";
    }
}
