package cn.sec.hn.lqedu.provider.docker;

import cn.sec.hn.lqedu.provider.ProviderException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Docker CLI 的最小执行封装。
 *
 * <p>只使用参数列表，不经过 shell；所有用户输入都以独立参数传入，避免命令注入。
 */
@Component
public class DockerCli {

    private final String command;
    private final Duration timeout;

    public DockerCli(
            @Value("${lqedu.provisioner.docker-command:docker}") String command,
            @Value("${lqedu.provisioner.command-timeout:PT60S}") Duration timeout
    ) {
        this.command = command;
        this.timeout = timeout;
    }

    public CommandResult execute(String... args) {
        return execute(Arrays.asList(args));
    }

    public CommandResult execute(List<String> args) {
        List<String> commandLine = new ArrayList<>(args.size() + 1);
        commandLine.add(command);
        commandLine.addAll(args);

        Process process;
        try {
            process = new ProcessBuilder(commandLine)
                    .redirectErrorStream(true)
                    .start();
        } catch (IOException error) {
            throw new ProviderException("无法执行 Docker 命令，请确认 provisioner 主机已安装 Docker CLI。", error);
        }

        try {
            boolean finished = process.waitFor(timeout.toSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new ProviderException("Docker 命令超时：" + String.join(" ", commandLine));
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return new CommandResult(process.exitValue(), output);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new ProviderException("Docker 命令被中断。", error);
        } catch (IOException error) {
            process.destroyForcibly();
            throw new ProviderException("读取 Docker 命令输出失败。", error);
        }
    }

    public String run(String... args) {
        return run(Arrays.asList(args));
    }

    public String run(List<String> args) {
        CommandResult result = execute(args);
        if (result.exitCode() != 0) {
            throw new ProviderException("Docker 命令失败：" + result.output());
        }
        return result.output();
    }

    public record CommandResult(int exitCode, String output) {
    }
}
