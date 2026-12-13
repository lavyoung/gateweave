package com.lavyoung.gateweave.center.gateway.nginx;

import org.junit.jupiter.api.Test;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommonsExecNginxCommandExecutorTests {

    private static final Duration COMMAND_TIMEOUT = Duration.ofSeconds(2);

    @Test
    void shouldExecuteValidationAndReloadCommands() throws URISyntaxException {
        // Given
        CommonsExecNginxCommandExecutor executor = executor(command("success"), command("success"),
                COMMAND_TIMEOUT);

        // When & Then
        assertThatCode(executor::validateConfiguration).doesNotThrowAnyException();
        assertThatCode(executor::reload).doesNotThrowAnyException();
    }

    @Test
    void shouldPreserveArgumentContainingSpaces() throws URISyntaxException {
        // Given
        CommonsExecNginxCommandExecutor executor = executor(command("assert-argument", "value with spaces"),
                command("success"), COMMAND_TIMEOUT);

        // When & Then
        assertThatCode(executor::validateConfiguration).doesNotThrowAnyException();
    }

    @Test
    void shouldReportExitCodeAndCommandOutput() throws URISyntaxException {
        // Given
        CommonsExecNginxCommandExecutor executor = executor(command("fail"), command("success"), COMMAND_TIMEOUT);

        // When & Then
        assertThatThrownBy(executor::validateConfiguration).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Nginx configuration validation failed with exit code 7")
                .hasMessageContaining("configuration invalid");
    }

    @Test
    void shouldTerminateCommandAfterTimeout() throws URISyntaxException {
        // Given
        Duration timeout = Duration.ofMillis(100);
        CommonsExecNginxCommandExecutor executor = executor(command("sleep"), command("success"), timeout);

        // When & Then
        assertThatThrownBy(executor::validateConfiguration).isInstanceOf(IllegalStateException.class)
                .hasMessage("Nginx configuration validation timed out after PT0.1S");
    }

    @Test
    void shouldReportExecutableStartFailure() throws URISyntaxException {
        // Given
        List<String> missingCommand = List.of("missing-gateweave-test-executable");
        CommonsExecNginxCommandExecutor executor = executor(missingCommand, command("success"), COMMAND_TIMEOUT);

        // When & Then
        assertThatThrownBy(executor::validateConfiguration).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Nginx configuration validation could not be executed")
                .hasMessageContaining("no command output");
    }

    @Test
    void shouldRejectInvalidCommandsAndTimeout() throws URISyntaxException {
        // Given
        List<String> validCommand = command("success");

        // When & Then
        assertThatThrownBy(() -> executor(List.of(), validCommand, COMMAND_TIMEOUT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("validationCommand must not be empty");
        assertThatThrownBy(() -> executor(List.of("java", " "), validCommand, COMMAND_TIMEOUT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("validationCommand must not contain blank arguments");
        assertThatThrownBy(() -> executor(validCommand, validCommand, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("commandTimeout must be greater than zero");
        assertThatThrownBy(() -> executor(validCommand, validCommand, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("commandTimeout must not be null");
    }

    private static CommonsExecNginxCommandExecutor executor(List<String> validationCommand,
            List<String> reloadCommand, Duration timeout) {
        return new CommonsExecNginxCommandExecutor(validationCommand, reloadCommand, timeout);
    }

    private static List<String> command(String... fixtureArguments) throws URISyntaxException {
        List<String> command = new ArrayList<>();
        command.add(javaExecutable().toString());
        command.add("-cp");
        command.add(Path.of(CommandFixture.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .toString());
        command.add(CommandFixture.class.getName());
        command.addAll(List.of(fixtureArguments));
        return List.copyOf(command);
    }

    private static Path javaExecutable() {
        Path binaryDirectory = Path.of(System.getProperty("java.home"), "bin");
        Path windowsExecutable = binaryDirectory.resolve("java.exe");
        return Files.exists(windowsExecutable) ? windowsExecutable : binaryDirectory.resolve("java");
    }

    public static final class CommandFixture {

        private CommandFixture() {
        }

        public static void main(String[] arguments) throws IOException, InterruptedException {
            switch (arguments[0]) {
                case "success" -> {
                    // No operation.
                }
                case "assert-argument" -> {
                    if (arguments.length != 2 || !"value with spaces".equals(arguments[1])) {
                        System.exit(9);
                    }
                }
                case "fail" -> {
                    try (FileOutputStream errorOutput = new FileOutputStream(FileDescriptor.err)) {
                        errorOutput.write("configuration invalid".getBytes(StandardCharsets.UTF_8));
                    }
                    System.exit(7);
                }
                case "sleep" -> Thread.sleep(Duration.ofSeconds(5).toMillis());
                default -> System.exit(10);
            }
        }
    }
}
