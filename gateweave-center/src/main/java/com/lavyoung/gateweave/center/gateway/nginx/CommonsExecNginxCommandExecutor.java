package com.lavyoung.gateweave.center.gateway.nginx;

import org.apache.commons.exec.*;
import org.springframework.util.Assert;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/**
 * 使用 Apache Commons Exec 执行本机 Nginx 管理命令。
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/12/11
 */
final class CommonsExecNginxCommandExecutor implements NginxCommandExecutor {

    private final CommandLine validationCommand;
    private final CommandLine reloadCommand;
    private final Duration commandTimeout;

    CommonsExecNginxCommandExecutor(List<String> validationCommand, List<String> reloadCommand,
            Duration commandTimeout) {
        this.validationCommand = commandLine(validationCommand, "validationCommand");
        this.reloadCommand = commandLine(reloadCommand, "reloadCommand");
        Assert.notNull(commandTimeout, "commandTimeout must not be null");
        Assert.isTrue(!commandTimeout.isZero() && !commandTimeout.isNegative(),
                "commandTimeout must be greater than zero");
        this.commandTimeout = commandTimeout;
    }

    @Override
    public void validateConfiguration() {
        execute(this.validationCommand, "Nginx configuration validation");
    }

    @Override
    public void reload() {
        execute(this.reloadCommand, "Nginx reload");
    }

    private void execute(CommandLine commandLine, String operation) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ExecuteWatchdog watchdog = ExecuteWatchdog.builder().setTimeout(this.commandTimeout).get();
        PumpStreamHandler streamHandler = new PumpStreamHandler(output);
        DefaultExecutor executor = DefaultExecutor.builder().setExecuteStreamHandler(streamHandler).get();
        executor.setWatchdog(watchdog);
        executor.setExitValue(0);

        try {
            executor.execute(commandLine);
        } catch (ExecuteException exception) {
            if (watchdog.killedProcess()) {
                throw new IllegalStateException(operation + " timed out after " + this.commandTimeout, exception);
            }
            throw new IllegalStateException(operation + " failed with exit code " + exception.getExitValue()
                    + ": " + commandOutput(output), exception);
        } catch (IOException exception) {
            throw new IllegalStateException(operation + " could not be executed: " + commandOutput(output),
                    exception);
        }
    }

    private static CommandLine commandLine(List<String> command, String parameterName) {
        Assert.notEmpty(command, parameterName + " must not be empty");
        for (String argument : command) {
            Assert.hasText(argument, parameterName + " must not contain blank arguments");
        }

        CommandLine commandLine = new CommandLine(command.get(0));
        command.subList(1, command.size()).forEach(commandLine::addArgument);
        return commandLine;
    }

    private static String commandOutput(ByteArrayOutputStream output) {
        String commandOutput = output.toString(StandardCharsets.UTF_8).strip();
        return commandOutput.isEmpty() ? "no command output" : commandOutput;
    }
}
