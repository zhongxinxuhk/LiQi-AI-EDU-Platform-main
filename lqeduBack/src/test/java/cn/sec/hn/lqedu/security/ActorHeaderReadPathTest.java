package cn.sec.hn.lqedu.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 「bearer 终态下旧身份头无读路径」的源码扫描验收（P0-2 子束 2）。
 *
 * <p>为什么是源码扫描而不是请求级断言：双证里请求级用例只能覆盖被探针触达的端点，
 * 无法证明「其余 180+ 个端点没有偷偷读旧头」。旧头字面量（{@code "X-LQEDU-Actor-}）
 * 是读路径的必要条件 —— 读头必须引用字符串常量 —— 因此把「字面量只允许出现在
 * {@code ActorResolver}」作为全仓纪律钉死；新增读点会立即点亮本用例。
 *
 * <p>与 {@code EndpointAuthScanTest} 同款防呆：扫描数量有下界，源码目录缺失或
 * 枚举失效时不允许静默通过。注释里出现 {@code X-LQEDU-Actor-*} 不算读路径
 * （模式串带前置引号，只命中字符串字面量）。
 */
class ActorHeaderReadPathTest {

    /** 主源码文件数下界（2026-10-10 实测 333 个；低于此数说明扫描失效）。 */
    private static final int MIN_SCANNED_FILES = 320;

    /** 唯一允许持有旧头字面量的文件（全仓唯一读点）。 */
    private static final String SOLE_READER = "cn/sec/hn/lqedu/auth/ActorResolver.java";

    /** 旧头字符串字面量：模式串带前置双引号，只命中代码中的字符串常量，不命中注释。 */
    private static final Pattern HEADER_LITERAL = Pattern.compile("\"X-LQEDU-Actor-");

    @Test
    void legacyActorHeaderLiteralsExistOnlyInActorResolver() throws IOException {
        Path sourceRoot = Path.of("src", "main", "java");
        assertThat(Files.isDirectory(sourceRoot))
                .as("未找到主源码目录 %s（surefire 工作目录应为 lqeduBack 模块根）", sourceRoot.toAbsolutePath())
                .isTrue();

        List<Path> javaFiles;
        try (Stream<Path> walk = Files.walk(sourceRoot)) {
            javaFiles = walk.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
        assertThat(javaFiles)
                .as("源码扫描疑似失效（预期不少于 %s 个文件），不允许静默空转", MIN_SCANNED_FILES)
                .hasSizeGreaterThanOrEqualTo(MIN_SCANNED_FILES);

        List<String> holders = new ArrayList<>();
        for (Path file : javaFiles) {
            if (HEADER_LITERAL.matcher(Files.readString(file)).find()) {
                holders.add(sourceRoot.relativize(file).toString().replace('\\', '/'));
            }
        }

        assertThat(holders)
                .as("X-LQEDU-Actor-* 字符串字面量只允许出现在 ActorResolver（唯一读点）；"
                        + "bearer 终态下任何新增读点都会让旧头重新变成伪造面")
                .containsExactly(SOLE_READER);
    }
}
