package cn.sec.hn.lqedu.console.docker;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HostOsCompatibilityTest {

    @Test
    void detectsAllFiveSupportedLinuxDistrosIncludingOpenEulerAndKylinV11() {
        // 1. Ubuntu 24.04
        Map<String, Object> ubuntu = HostOsCompatibility.analyze(
                "ID=ubuntu\nVERSION_ID=\"24.04\"\nPRETTY_NAME=\"Ubuntu 24.04.1 LTS\"\n",
                "", "", true, "", "", "Linux", "amd64");
        assertThat(ubuntu.get("osFamily")).isEqualTo("ubuntu");
        assertThat(ubuntu.get("supported")).isEqualTo(true);
        assertThat(ubuntu.get("arch")).isEqualTo("x86_64");
        assertThat(ubuntu.get("cgroupVersion")).isEqualTo("cgroup v2");

        // 2. Debian 12
        Map<String, Object> debian = HostOsCompatibility.analyze(
                "ID=debian\nVERSION_ID=\"12\"\nPRETTY_NAME=\"Debian GNU/Linux 12 (bookworm)\"\n",
                "", "", true, "", "", "Linux", "amd64");
        assertThat(debian.get("osFamily")).isEqualTo("debian");
        assertThat(debian.get("supported")).isEqualTo(true);

        // 3. Rocky Linux 9 + SELinux enforcing
        Map<String, Object> rocky = HostOsCompatibility.analyze(
                "ID=\"rocky\"\nVERSION_ID=\"9.4\"\nPRETTY_NAME=\"Rocky Linux 9.4 (Blue Onyx)\"\n",
                "", "", true, "1", "", "Linux", "amd64");
        assertThat(rocky.get("osFamily")).isEqualTo("rocky");
        assertThat(rocky.get("supported")).isEqualTo(true);
        assertThat(rocky.get("selinuxMode")).isEqualTo("enforcing");
        assertThat((List<?>) rocky.get("warnings")).isNotEmpty();

        // 4. openEuler 24.03 LTS (aarch64)
        Map<String, Object> openEuler = HostOsCompatibility.analyze(
                "ID=\"openEuler\"\nVERSION_ID=\"24.03\"\nPRETTY_NAME=\"openEuler 24.03 (LTS)\"\n",
                "", "openEuler release 24.03 (LTS)\n", true, "0", "", "Linux", "aarch64");
        assertThat(openEuler.get("osFamily")).isEqualTo("openeuler");
        assertThat(openEuler.get("supported")).isEqualTo(true);
        assertThat(openEuler.get("arch")).isEqualTo("aarch64");
        assertThat(openEuler.get("zeroJniUnixSocket")).isEqualTo(true);

        // 5. 银河麒麟高级服务器操作系统 V11 (Kylin V11 + aarch64 + KYSEC)
        Map<String, Object> kylin = HostOsCompatibility.analyze(
                "NAME=\"Kylin Linux Advanced Server\"\nID=\"kylin\"\nVERSION_ID=\"V11\"\nPRETTY_NAME=\"Kylin Linux Advanced Server V11\"\n",
                "Kylin Linux Advanced Server release V11 (Halberd)\n", "", true, "0", "normal", "Linux", "arm64");
        assertThat(kylin.get("osFamily")).isEqualTo("kylin");
        assertThat(kylin.get("supported")).isEqualTo(true);
        assertThat(kylin.get("arch")).isEqualTo("aarch64");
        assertThat(kylin.get("kysecStatus")).isEqualTo("normal");
        assertThat((List<?>) kylin.get("warnings")).anyMatch(w -> String.valueOf(w).contains("KYSEC"));
    }

    @Test
    void negotiatesDockerApiVersionAcrossLegacyOpenEulerKylinPodmanAndModernDocker() {
        // openEuler docker-engine 18.09
        assertThat(DockerEngineClient.negotiateApiPrefix("1.39", "1.12")).isEqualTo("/v1.39");
        // 银河麒麟 V11 Docker 20.10 / Podman 4.x
        assertThat(DockerEngineClient.negotiateApiPrefix("1.41", "1.12")).isEqualTo("/v1.41");
        // Ubuntu/Debian/Rocky Docker 27.x
        assertThat(DockerEngineClient.negotiateApiPrefix("1.47", "1.24")).isEqualTo("/v1.47");
        // Future Docker 29.x with MinAPIVersion 1.44 -> clamped to 1.47
        assertThat(DockerEngineClient.negotiateApiPrefix("1.50", "1.44")).isEqualTo("/v1.47");
        // Future daemon requiring MinAPIVersion 1.48 -> honors server minimum
        assertThat(DockerEngineClient.negotiateApiPrefix("1.52", "1.48")).isEqualTo("/v1.48");
        // Missing/mock server without ApiVersion -> unversioned fallback
        assertThat(DockerEngineClient.negotiateApiPrefix("", "")).isEmpty();
    }
}
