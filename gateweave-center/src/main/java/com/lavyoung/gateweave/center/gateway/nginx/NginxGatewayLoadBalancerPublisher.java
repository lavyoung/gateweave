package com.lavyoung.gateweave.center.gateway.nginx;

import com.lavyoung.gateweave.center.gateway.application.GatewayLoadBalancerPublisher;
import com.lavyoung.gateweave.center.gateway.domain.GatewayNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 通过 Nginx upstream 文件发布网关节点负载配置。
 *
 * <p>该适配器只管理一个明确配置的网关分组。发布过程由进程内锁串行化：
 * 渲染候选内容、比较现有文件、原子替换、校验 Nginx 配置并执行 reload。</p>
 *
 * <p>Nginx 校验或重载失败时恢复发布前的文件。重载失败后还会重新校验并加载旧配置，
 * 尽量保持磁盘配置与 Nginx 运行状态一致。</p>
 *
 * @author <a href="mailto:lavyoung1325@outlook.com">lavyoung</a>
 * @version 1.0.0
 * @date 2026/12/10
 */
final class NginxGatewayLoadBalancerPublisher implements GatewayLoadBalancerPublisher {

    private final String managedGatewayGroupId;
    private final Path configurationPath;
    private final NginxUpstreamConfigurationRenderer renderer;
    private final NginxCommandExecutor commandExecutor;
    private final Lock publicationLock = new ReentrantLock();

    /**
     * 创建 Nginx 负载配置发布适配器。
     *
     * @param managedGatewayGroupId 当前 Nginx 实例负责的网关分组
     * @param configurationPath     正式 upstream 配置文件路径
     * @param renderer              upstream 配置渲染器
     * @param commandExecutor       Nginx 命令执行边界
     * @throws NullPointerException     任一参数为 null 时抛出
     * @throws IllegalArgumentException managedGatewayGroupId 为空白时抛出
     */
    NginxGatewayLoadBalancerPublisher(String managedGatewayGroupId, Path configurationPath,
            NginxUpstreamConfigurationRenderer renderer, NginxCommandExecutor commandExecutor) {
        this.managedGatewayGroupId =
                Objects.requireNonNull(managedGatewayGroupId, "managedGatewayGroupId must not be null").strip();
        if (this.managedGatewayGroupId.isEmpty()) {
            throw new IllegalArgumentException("managedGatewayGroupId must not be blank");
        }
        this.configurationPath =
                Objects.requireNonNull(configurationPath, "configurationPath must not be null").toAbsolutePath()
                        .normalize();
        this.renderer = Objects.requireNonNull(renderer, "renderer must not be null");
        this.commandExecutor = Objects.requireNonNull(commandExecutor, "commandExecutor must not be null");
    }

    @Override
    public boolean publish(String gatewayGroupId, List<GatewayNode> onlineNodes) {
        gatewayGroupId = Objects.requireNonNull(gatewayGroupId, "gatewayGroupId must not be null").strip();
        if (gatewayGroupId.isEmpty()) {
            throw new IllegalArgumentException("gatewayGroupId must not be blank");
        }
        if (!this.managedGatewayGroupId.equals(gatewayGroupId)) {
            throw new IllegalArgumentException(
                    "gatewayGroupId is not managed by this Nginx publisher: " + gatewayGroupId);
        }
        byte[] candidateContent = this.renderer.render(onlineNodes).getBytes(StandardCharsets.UTF_8);
        this.publicationLock.lock();
        try {
            return publishLocked(gatewayGroupId, candidateContent);
        } finally {
            this.publicationLock.unlock();
        }
    }

    /**
     * 在当前发布实例已经持有锁的前提下完成配置比较、替换、校验和重载。
     *
     * @param gatewayGroupId   分组标识，用于失败信息
     * @param candidateContent 待发布配置内容
     * @return 实际更新配置时返回 true，配置未变化时返回 false
     */
    private boolean publishLocked(String gatewayGroupId, byte[] candidateContent) {
        byte[] previousContent = readCurrentConfiguration(gatewayGroupId);
        if (Arrays.equals(previousContent, candidateContent)) {
            return false;
        }
        replaceConfiguration(candidateContent, gatewayGroupId);
        try {
            this.commandExecutor.validateConfiguration();
        } catch (RuntimeException exception) {
            restoreAfterValidationFailure(previousContent, gatewayGroupId, exception);
            throw publicationFailure("Nginx configuration validation failed", gatewayGroupId, exception);
        }
        try {
            this.commandExecutor.reload();
        } catch (RuntimeException exception) {
            restoreAfterReloadFailure(previousContent, gatewayGroupId, exception);
            throw publicationFailure("Nginx configuration reload failed", gatewayGroupId, exception);
        }
        return true;
    }

    /**
     * 读取发布前的配置快照。
     *
     * @param gatewayGroupId 分组标识，用于失败信息
     * @return 文件存在时返回配置字节，否则返回 null
     */
    private byte[] readCurrentConfiguration(String gatewayGroupId) {
        try {
            return Files.exists(this.configurationPath) ? Files.readAllBytes(this.configurationPath) : null;
        } catch (IOException e) {
            throw publicationFailure("Failed to read current Nginx configuration", gatewayGroupId, e);
        }
    }

    /**
     * 使用同目录临时文件原子替换正式配置。
     *
     * @param content        待写入内容
     * @param gatewayGroupId 分组标识，用于失败信息
     */
    private void replaceConfiguration(byte[] content, String gatewayGroupId) {
        Path parentDirectory = this.configurationPath.getParent();
        try {
            Files.createDirectories(parentDirectory);
            Path tempFile =
                    Files.createTempFile(parentDirectory, this.configurationPath.getFileName().toString(), ".tmp");
            try {
                Files.write(tempFile, content, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                Files.move(tempFile, this.configurationPath, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tempFile);
            }
        } catch (IOException e) {
            throw publicationFailure("Failed to replace Nginx configuration", gatewayGroupId, e);
        }
    }

    /**
     * 校验失败时只恢复磁盘文件。
     *
     * <p>此时尚未执行 reload，Nginx 工作进程仍然使用旧配置。</p>
     */
    private void restoreAfterValidationFailure(byte[] previousContent, String gatewayGroupId,
            RuntimeException publicationException) {
        try {
            restoreConfiguration(previousContent, gatewayGroupId);
        } catch (RuntimeException runtimeException) {
            publicationException.addSuppressed(runtimeException);
        }
    }

    /**
     * reload 失败时恢复文件，并尝试重新加载旧配置。
     */
    private void restoreAfterReloadFailure(byte[] previousContent, String gatewayGroupId,
            RuntimeException publicationException) {
        try {
            restoreConfiguration(previousContent, gatewayGroupId);
            this.commandExecutor.validateConfiguration();
            this.commandExecutor.reload();
        } catch (RuntimeException rollbackException) {
            publicationException.addSuppressed(rollbackException);
        }
    }

    private void restoreConfiguration(byte[] previousContent, String gatewayGroupId) {
        if (previousContent == null) {
            try {
                Files.deleteIfExists(this.configurationPath);
            } catch (IOException exception) {
                throw publicationFailure("Failed to remove rejected Nginx configuration", gatewayGroupId, exception);
            }
            return;
        }
        replaceConfiguration(previousContent, gatewayGroupId);
    }

    private IllegalStateException publicationFailure(String message, String gatewayGroupId, Throwable cause) {
        return new IllegalStateException(message + " for gateway group " + gatewayGroupId, cause);
    }
}
