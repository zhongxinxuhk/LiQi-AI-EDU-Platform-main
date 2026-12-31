package cn.sec.hn.lqedu.lab;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * 生产级实训沙箱代码判题引擎：
 * <ul>
 *   <li>当测试用例以 {@code exec:} 开头时（如 {@code exec:assert add(2,3)==5}），将学生代码与断言脚本写入隔离沙箱执行：
 *     <ul>
 *       <li>{@code DOCKER} 模式：拉起无网络/只读根/限 CPU+内存（--network=none --cpus=1 --memory=256m --read-only）容器运行 Python 断言；</li>
 *       <li>{@code SUBPROCESS} 模式：在隔离临时目录内启动限时子进程执行 Python 断言（适用于轻量级环境与自动化测试）；</li>
 *     </ul>
 *   </li>
 *   <li>普通关键字测试用例保持向后兼容，直接做源码关键字匹配。</li>
 * </ul>
 */
@Component
public class LabSandboxEvaluator {

    public record ExecutionOutcome(boolean passed, String output) {}

    private static final int MAX_OUTPUT_CHARS = 1000;

    private final String mode;
    private final String dockerCommand;
    private final String sandboxImage;
    private final String pythonCommand;
    private final long timeoutSeconds;

    public LabSandboxEvaluator(
            @Value("${lqedu.lab.evaluator.mode:SUBPROCESS}") String mode,
            @Value("${lqedu.lab.evaluator.docker-command:docker}") String dockerCommand,
            @Value("${lqedu.lab.evaluator.sandbox-image:python:3.12-alpine}") String sandboxImage,
            @Value("${lqedu.lab.evaluator.python-command:python3}") String pythonCommand,
            @Value("${lqedu.lab.evaluator.timeout-seconds:8}") long timeoutSeconds
    ) {
        this.mode = mode == null ? "SUBPROCESS" : mode.trim().toUpperCase(Locale.ROOT);
        this.dockerCommand = dockerCommand;
        this.sandboxImage = sandboxImage;
        this.pythonCommand = pythonCommand;
        this.timeoutSeconds = Math.max(1L, Math.min(timeoutSeconds, 60L));
    }

    public ExecutionOutcome evaluateCase(String studentCode, String expectedSpec) {
        String code = studentCode == null ? "" : studentCode;
        String spec = expectedSpec == null ? "" : expectedSpec.trim();
        if (!spec.regionMatches(true, 0, "exec:", 0, 5)) {
            boolean hit = code.toLowerCase(Locale.ROOT).contains(spec.toLowerCase(Locale.ROOT));
            return new ExecutionOutcome(hit, hit ? "keyword matched" : "keyword missing");
        }

        if ("KEYWORD".equals(mode)) {
            return new ExecutionOutcome(false, "sandbox execution disabled (mode=KEYWORD)");
        }

        String assertionScript = spec.substring(5).trim();
        if (assertionScript.isEmpty()) {
            return new ExecutionOutcome(false, "empty exec assertion");
        }

        Path workdir = null;
        try {
            workdir = Files.createTempDirectory("lqedu-eval-");
            Path runner = workdir.resolve("eval_runner.py");
            String combined = code + "\n\n# --- LQEDU TEST ASSERTION ---\n" + assertionScript + "\n";
            Files.writeString(runner, combined, StandardCharsets.UTF_8);

            List<String> cmd = buildCommand(workdir);
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(workdir.toFile());
            pb.redirectErrorStream(true);
            Process process = pb.start();
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return new ExecutionOutcome(false, "sandbox timeout after " + timeoutSeconds + "s");
            }
            String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (out.length() > MAX_OUTPUT_CHARS) {
                out = out.substring(0, MAX_OUTPUT_CHARS) + "...(truncated)";
            }
            boolean passed = process.exitValue() == 0;
            return new ExecutionOutcome(passed, out.isEmpty() ? (passed ? "exit 0" : "exit " + process.exitValue()) : out);
        } catch (Exception ex) {
            return new ExecutionOutcome(false, "sandbox error: " + ex.getMessage());
        } finally {
            cleanup(workdir);
        }
    }

    private List<String> buildCommand(Path workdir) {
        if ("DOCKER".equals(mode)) {
            List<String> cmd = new ArrayList<>();
            cmd.add(dockerCommand);
            cmd.add("run");
            cmd.add("--rm");
            cmd.add("--network=none");
            cmd.add("--cpus=1");
            cmd.add("--memory=256m");
            cmd.add("--pids-limit=64");
            cmd.add("--read-only");
            cmd.add("--tmpfs");
            cmd.add("/tmp:rw,noexec,nosuid,size=32m");
            cmd.add("-v");
            cmd.add(workdir.toAbsolutePath() + ":/work:ro");
            cmd.add(sandboxImage);
            cmd.add("python3");
            cmd.add("-I");
            cmd.add("/work/eval_runner.py");
            return cmd;
        }
        return List.of(pythonCommand, "-I", workdir.resolve("eval_runner.py").toAbsolutePath().toString());
    }

    private void cleanup(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
